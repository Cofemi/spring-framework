/*
 * Copyright 2002-2020 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.beans.factory.support;

import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.FactoryBeanNotInitializedException;
import org.springframework.lang.Nullable;

/**
 * Support base class for singleton registries which need to handle
 * {@link org.springframework.beans.factory.FactoryBean} instances,
 * integrated with {@link DefaultSingletonBeanRegistry}'s singleton management.
 *
 * <p>Serves as base class for {@link AbstractBeanFactory}.
 *
 * ------------------------------------------------------------<br/>
 * 本类为需要处理 {@link org.springframework.beans.factory.FactoryBean} 的单例注册表
 * 提供支持逻辑，并与 {@link DefaultSingletonBeanRegistry} 的单例管理集成。
 *
 * 本类职责要点：
 *  - 为 FactoryBean 创建的目标对象维护专用缓存（factoryBeanObjectCache），用于缓存 FactoryBean
 *    创建且为单例的目标实例，避免重复创建；该缓存与父类的单例缓存互补。
 *  - 提供从 FactoryBean 获取目标对象的统一流程：考虑 FactoryBean 是否为单例、是否需要后处理、
 *    安全管理器（SecurityManager）上下文、以及循环依赖/并发场景下的处理。
 *  - 对 FactoryBean#getObject() 的调用做异常/空值处理：对于尚未完全初始化的 FactoryBean，
 *    可能会返回 null；对于这种情况，本类在单例创建期抛出异常以避免不一致，非创建期用 NullBean 占位。
 *  - 提供后处理（postProcessObjectFromFactoryBean）钩子，供子类（如 AbstractBeanFactory）应用后处理器。
 *  - 覆盖父类的缓存清理逻辑以确保 factoryBeanObjectCache 在移除/清空单例缓存时一并清理。
 *  - 在涉及单例目标对象缓存或创建时使用单例互斥锁（getSingletonMutex()）保证线程安全。
 * ------------------------------------------------------------
 *
 * @author Juergen Hoeller
 * @since 2.5.1
 */
public abstract class FactoryBeanRegistrySupport extends DefaultSingletonBeanRegistry {

	/**
	 * Cache of singleton objects created by FactoryBeans: FactoryBean name to object.<br/>
	 * 缓存 FactoryBean 创建的目标对象实例（仅缓存那些由 FactoryBean 创建且被视为单例的目标对象）。
	 * 该缓存与父类的 singletonObjects 不同：父类缓存的是容器级别注册的单例实例，
	 * 本缓存为 FactoryBean 特有的目标对象缓存，用于避免重复创建和加速访问。
	 * */
	private final Map<String, Object> factoryBeanObjectCache = new ConcurrentHashMap<>(16);


	/**
	 * Determine the type for the given FactoryBean.
	 * @param factoryBean the FactoryBean instance to check
	 * @return the FactoryBean's object type,
	 * or {@code null} if the type cannot be determined yet
	 */
	@Nullable
	protected Class<?> getTypeForFactoryBean(FactoryBean<?> factoryBean) {
		try {
			if (System.getSecurityManager() != null) {
				return AccessController.doPrivileged(
						(PrivilegedAction<Class<?>>) factoryBean::getObjectType, getAccessControlContext());
			}
			else {
				return factoryBean.getObjectType();
			}
		}
		catch (Throwable ex) {
			// Thrown from the FactoryBean's getObjectType implementation.
			logger.info("FactoryBean threw exception from getObjectType, despite the contract saying " +
					"that it should return null if the type of its object cannot be determined yet", ex);
			return null;
		}
	}

	/**
	 * Obtain an object to expose from the given FactoryBean, if available
	 * in cached form. Quick check for minimal synchronization.<br/>
	 * 该方法仅做快速的缓存检查（不做复杂同步）。返回值来自于 {@link #factoryBeanObjectCache}，
	 * 若缓存中不存在则返回 null。调用方（通常是 BeanFactory 的获取流程）应在必要时进入更严格的同步
	 * 区域以完成创建或后处理。
	 * @param beanName the name of the bean
	 * @return the object obtained from the FactoryBean,
	 * or {@code null} if not available
	 */
	@Nullable
	protected Object getCachedObjectForFactoryBean(String beanName) {
		return this.factoryBeanObjectCache.get(beanName);
	}

	/**
	 * Obtain an object to expose from the given FactoryBean.<br/>
	 * 该方法负责从给定的 FactoryBean 中获取要对外暴露的目标对象，流程要点：
	 *  <li>- 若 FactoryBean 声明其目标对象为单例（factory.isSingleton()）且 FactoryBean 自身为容器单例，
	 * 	    则在单例互斥锁（getSingletonMutex()）下检查/创建/缓存目标对象，保证线程安全与唯一性；</li>
	 *  <li>- 在单例创建期间遇到循环依赖时，可能会临时返回未进行后处理的对象（以避免死锁/重新入栈）；</li>
	 *  <li>- 对于非单例目标或非单例 FactoryBean，每次直接调用 FactoryBean#getObject() 创建新的目标对象；</li>
	 *  <li>- 若 shouldPostProcess 为 true，则会对获取到的目标对象调用 postProcessObjectFromFactoryBean 进行后处理；</li>
	 *  <li>- 仅当 FactoryBean 所在的单例仍然在容器中（containsSingleton(beanName)）时才会把单例目标对象放入 factoryBeanObjectCache 缓存。</li>
	 * @param factory the FactoryBean instance
	 * @param beanName the name of the bean
	 * @param shouldPostProcess whether the bean is subject to post-processing
	 * @return the object obtained from the FactoryBean
	 * @throws BeanCreationException if FactoryBean object creation failed
	 * @see org.springframework.beans.factory.FactoryBean#getObject()
	 *
	 */
	protected Object getObjectFromFactoryBean(FactoryBean<?> factory, String beanName, boolean shouldPostProcess) {
		// factory.isSingleton() => 该 FactoryBean 创建的目标对象是单例的
		// containsSingleton(beanName) => FactoryBean自身在容器单例池中，即该 FactoryBean自身是单例的
		if (factory.isSingleton() && containsSingleton(beanName)) {
			// 获取单例全局锁：保证单例目标对象创建/缓存的线程安全，避免并发重复创建
			synchronized (getSingletonMutex()) {
				// 尝试从factoryBeanObjectCache缓存中获取
				Object object = this.factoryBeanObjectCache.get(beanName);
				// 如果没有获取到 则调用 doGetObjectFromFactoryBean 获取一个 object
				if (object == null) {
					object = doGetObjectFromFactoryBean(factory, beanName);
					// 确保在调用 FactoryBean#getObject() 的过程中（例如自定义 getBean 导致的循环依赖）
					// 目标对象不会被其它线程或循环依赖处理逻辑已放入 factoryBeanObjectCache。
					// 只有当缓存中尚未存在该对象时，才对从 FactoryBean 返回的 object 进行后处理并缓存，
					// 以避免重复处理或覆盖已经放入缓存的实例。
					// Only post-process and store if not put there already during getObject() call above
					// (e.g. because of circular reference processing triggered by custom getBean calls)
					Object alreadyThere = this.factoryBeanObjectCache.get(beanName);
					// 如果从 factoryBeanObjectCache 获取到了目标，则更新 object
					if (alreadyThere != null) {
						object = alreadyThere;
					}
					// 否则执行后处理和缓存
					else {
						if (shouldPostProcess) {
							if (isSingletonCurrentlyInCreation(beanName)) {
								// Temporarily return non-post-processed object, not storing it yet..
								return object;
							}
							beforeSingletonCreation(beanName);
							try {
								object = postProcessObjectFromFactoryBean(object, beanName);
							}
							catch (Throwable ex) {
								throw new BeanCreationException(beanName,
										"Post-processing of FactoryBean's singleton object failed", ex);
							}
							finally {
								afterSingletonCreation(beanName);
							}
						}
						if (containsSingleton(beanName)) {
							this.factoryBeanObjectCache.put(beanName, object);
						}
					}
				}
				return object;
			}
		}
		// 非单例场景（目标对象非单例/FactoryBean自身非单例）：直接创建新的目标对象
		else {
			Object object = doGetObjectFromFactoryBean(factory, beanName);
			if (shouldPostProcess) {
				try {
					object = postProcessObjectFromFactoryBean(object, beanName);
				}
				catch (Throwable ex) {
					throw new BeanCreationException(beanName, "Post-processing of FactoryBean's object failed", ex);
				}
			}
			return object;
		}
	}

	/**
	 * Obtain an object to expose from the given FactoryBean. <br/>
	 *
	 * <p>该方法为实际调用 FactoryBean#getObject() 的封装，包含：
	 *  - 若存在 SecurityManager，则在合适的 AccessControlContext 下以特权方式执行调用；
	 *  - 将 FactoryBean 抛出的 FactoryBeanNotInitializedException 映射为 BeanCurrentlyInCreationException，
	 *    以便上层正确识别“工厂本身尚在创建中”的语义；
	 *  - 对 getObject() 返回的 null 值做特殊处理：
	 *      * 如果该 bean 当前处于创建中（单例创建阶段），认为这是不合法的空返回并抛出 BeanCurrentlyInCreationException；
	 *      * 否则用容器内部的占位对象 NullBean 代替 null，以避免在缓存中存放真实的 null 值（容器中不允许直接缓存 null）。
	 * </p>
	 * @param factory the FactoryBean instance
	 * @param beanName the name of the bean
	 * @return the object obtained from the FactoryBean
	 * @throws BeanCreationException if FactoryBean object creation failed
	 * @see org.springframework.beans.factory.FactoryBean#getObject()
	 *
	 */
	private Object doGetObjectFromFactoryBean(FactoryBean<?> factory, String beanName) throws BeanCreationException {
		Object object;
		// 调用 FactoryBean 的 getObject() 方法创建目标对象（兼容 Java 安全管理器场景）
		try {
			if (System.getSecurityManager() != null) {
				AccessControlContext acc = getAccessControlContext();
				try {
					object = AccessController.doPrivileged((PrivilegedExceptionAction<Object>) factory::getObject, acc);
				}
				catch (PrivilegedActionException pae) {
					throw pae.getException();
				}
			}
			else {
				object = factory.getObject();
			}
		}
		catch (FactoryBeanNotInitializedException ex) {
			throw new BeanCurrentlyInCreationException(beanName, ex.toString());
		}
		catch (Throwable ex) {
			throw new BeanCreationException(beanName, "FactoryBean threw exception on object creation", ex);
		}

		// Do not accept a null value for a FactoryBean that's not fully
		// initialized yet: Many FactoryBeans just return null then.
		// 如果获取到的 object 为空
		if (object == null) {
			// 若该单例Bean（FactoryBean生产的目标对象）正处于创建中状态（singletonsCurrentlyInCreation标记）：抛出异常
			if (isSingletonCurrentlyInCreation(beanName)) {
				throw new BeanCurrentlyInCreationException(
						beanName, "FactoryBean which is currently in creation returned null from getObject");
			}
			// 非创建中状态：将 null 包装为 NullBean（Spring 容器不允许存储 null，NullBean 作为占位符，且其 equals 方法返回 false 避免缓存冲突）
			object = new NullBean();
		}
		return object;
	}

	/**
	 * Post-process the given object that has been obtained from the FactoryBean.
	 * The resulting object will get exposed for bean references.
	 * <p>The default implementation simply returns the given object as-is.
	 * Subclasses may override this, for example, to apply post-processors.<br/>
	 * <p>后置处理，默认直接返回，可被子类重写。</p>
	 * <p>子类可以在此方法中应用 BeanPostProcessor、AOP 代理或其它包装逻辑，以便对
	 * FactoryBean 产生的原始对象做进一步处理后再暴露给用户代码。</p>
	 */
	protected Object postProcessObjectFromFactoryBean(Object object, String beanName) throws BeansException {
		return object;
	}

	/**
	 * Get a FactoryBean for the given bean if possible.
	 * <p>若传入的 beanInstance 不是 FactoryBean 类型，则抛出 BeanCreationException。</p>
	 * @param beanName the name of the bean
	 * @param beanInstance the corresponding bean instance
	 * @return the bean instance as FactoryBean
	 * @throws BeansException if the given bean cannot be exposed as a FactoryBean
	 *
	 */
	protected FactoryBean<?> getFactoryBean(String beanName, Object beanInstance) throws BeansException {
		if (!(beanInstance instanceof FactoryBean)) {
			throw new BeanCreationException(beanName,
					"Bean instance of type [" + beanInstance.getClass() + "] is not a FactoryBean");
		}
		return (FactoryBean<?>) beanInstance;
	}

	/**
	 * Overridden to clear the FactoryBean object cache as well.
	 */
	@Override
	protected void removeSingleton(String beanName) {
		synchronized (getSingletonMutex()) {
			super.removeSingleton(beanName);
			this.factoryBeanObjectCache.remove(beanName);
		}
	}

	/**
	 * Overridden to clear the FactoryBean object cache as well.
	 */
	@Override
	protected void clearSingletonCache() {
		synchronized (getSingletonMutex()) {
			super.clearSingletonCache();
			this.factoryBeanObjectCache.clear();
		}
	}

	/**
	 * Return the security context for this bean factory. If a security manager
	 * is set, interaction with the user code will be executed using the privileged
	 * of the security context returned by this method.
	 * @see AccessController#getContext()
	 */
	protected AccessControlContext getAccessControlContext() {
		return AccessController.getContext();
	}

}
