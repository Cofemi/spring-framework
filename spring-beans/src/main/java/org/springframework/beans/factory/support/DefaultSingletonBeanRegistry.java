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

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCreationNotAllowedException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.config.SingletonBeanRegistry;
import org.springframework.core.SimpleAliasRegistry;
import org.springframework.lang.Nullable;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/**
 * Generic registry for shared bean instances, implementing the
 * {@link org.springframework.beans.factory.config.SingletonBeanRegistry}.
 * Allows for registering singleton instances that should be shared
 * for all callers of the registry, to be obtained via bean name.
 *
 * <p>Also supports registration of
 * {@link org.springframework.beans.factory.DisposableBean} instances,
 * (which might or might not correspond to registered singletons),
 * to be destroyed on shutdown of the registry. Dependencies between
 * beans can be registered to enforce an appropriate shutdown order.
 *
 * <p>This class mainly serves as base class for
 * {@link org.springframework.beans.factory.BeanFactory} implementations,
 * factoring out the common management of singleton bean instances. Note that
 * the {@link org.springframework.beans.factory.config.ConfigurableBeanFactory}
 * interface extends the {@link SingletonBeanRegistry} interface.
 *
 * <p>Note that this class assumes neither a bean definition concept
 * nor a specific creation process for bean instances, in contrast to
 * {@link AbstractBeanFactory} and {@link DefaultListableBeanFactory}
 * (which inherit from it). Can alternatively also be used as a nested
 * helper to delegate to.
 *
 * <hr/>
 * <p>通用的共享单例 Bean 实例注册表，实现了
 * {@link org.springframework.beans.factory.config.SingletonBeanRegistry}。允许注册
 * 应被注册表的所有调用方共享的单例实例，可通过 bean 名称获取。</p>
 *
 * <p>同时支持注册 {@link org.springframework.beans.factory.DisposableBean} 实例
 *（这些实例可能对应已注册的单例，也可能不对应），并在注册表关闭时对其执行销毁。
 * 可以注册 bean 之间的依赖关系以确保按合适的顺序进行关闭与销毁。</p>
 *
 * <p>本类主要作为 {@link org.springframework.beans.factory.BeanFactory} 实现的基类，
 * 抽取了单例实例管理的通用逻辑。注意 {@link org.springframework.beans.factory.config.ConfigurableBeanFactory}
 * 接口扩展了 {@link SingletonBeanRegistry}。</p>
 *
 * <p>与继承自它的 {@link AbstractBeanFactory} 和 {@link DefaultListableBeanFactory} 相比，
 * 本类既不假定存在 bean 定义的概念，也不依赖特定的创建流程；也可作为嵌套的辅助类进行委托使用。</p>
 *
 * <hr/>
 * 类作用总结：
 * <ul>
 *   <li>管理并缓存完全初始化的单例实例（主缓存），支持按名称获取单例。</li>
 *   <li>提供早期引用与单例工厂的三级缓存机制以处理循环依赖（early references）。</li>
 *   <li>记录正在创建、已注册与需销毁的单例，并支持按依赖顺序销毁。</li>
 *   <li>暴露单例互斥锁（singleton mutex），供子类在扩展的单例创建阶段进行同步，避免死锁。</li>
 * </ul>
 * <hr/>
 *
 * @author Juergen Hoeller
 * @since 2.0
 * @see #registerSingleton
 * @see #registerDisposableBean
 * @see org.springframework.beans.factory.DisposableBean
 * @see org.springframework.beans.factory.config.ConfigurableBeanFactory
 */
public class DefaultSingletonBeanRegistry extends SimpleAliasRegistry implements SingletonBeanRegistry {

	/** Maximum number of suppressed exceptions to preserve. */
	private static final int SUPPRESSED_EXCEPTIONS_LIMIT = 100;


	/**
	 * Cache of singleton objects: bean name to bean instance. <br/>
	 * 完全初始化并对外可用的单例 bean 的主缓存。键为 bean 名称，值为对应的实例。
	 * */
	private final Map<String, Object> singletonObjects = new ConcurrentHashMap<>(256);

	/**
	 * Cache of singleton factories: bean name to ObjectFactory. <br/>
	 * 存放用于创建早期引用（early-reference）的工厂。早期引用通常是未完全初始化的对象引用，
	 * 在某些情况下（如解决循环依赖）会通过工厂创建并暴露给其他 bean 使用。
	 * */
	private final Map<String, ObjectFactory<?>> singletonFactories = new HashMap<>(16);

	/**
	 * Cache of early singleton objects: bean name to bean instance.<br/>
	 * 存放早期引用（early singleton）实例的缓存，用于在循环依赖时尽早暴露部分初始化的实例。
	 * */
	private final Map<String, Object> earlySingletonObjects = new ConcurrentHashMap<>(16);

	/**
	 * Set of registered singletons, containing the bean names in registration order.<br/>
	 * 存储已进入注册流程的单例 bean 名称（按注册顺序）。注意：当 bean 进入注册流程时就会加入该集合，
	 * 无论是通过暴露工厂方法（addSingletonFactory）还是已完成初始化（addSingleton）。
	 * */
	private final Set<String> registeredSingletons = new LinkedHashSet<>(256);

	/**
	 * Names of beans that are currently in creation.<br/>
	 * 存放当前正在创建（初始化）中的 bean 名称集合。
	 * <p>通过 Collections.newSetFromMap(new ConcurrentHashMap<>(16)) 获得并发安全的 Set 实现。</p>
	 * */
	private final Set<String> singletonsCurrentlyInCreation =
			Collections.newSetFromMap(new ConcurrentHashMap<>(16));

	/**
	 * Names of beans currently excluded from in creation checks.<br/>
	 * 需要被排除在“是否正在创建”检查之外的 bean 名称集合（一个白名单）。名单中的 bean 将跳过 Spring 的“是否正在创建中”校验。
	 * */
	private final Set<String> inCreationCheckExclusions =
			Collections.newSetFromMap(new ConcurrentHashMap<>(16));

	/** Collection of suppressed Exceptions, available for associating related causes. */
	@Nullable
	private Set<Exception> suppressedExceptions;

	/** Flag that indicates whether we're currently within destroySingletons. */
	private boolean singletonsCurrentlyInDestruction = false;

	/**
	 * Disposable bean instances: bean name to disposable instance.<hr/>
	 * 存放需要在容器关闭时执行销毁逻辑的 DisposableBean 实例（按 bean 名称保存）。
	 * */
	private final Map<String, Object> disposableBeans = new LinkedHashMap<>();

	/**
	 * Map between containing bean names: bean name to Set of bean names that the bean contains.<br/>
	 * bean -> 该 bean 包含的内部 bean（内含关系，即 outer bean -> inner bean set）。
	 * */
	private final Map<String, Set<String>> containedBeanMap = new ConcurrentHashMap<>(16);

	/**
	 * Map between dependent bean names: bean name to Set of dependent bean names.<br/>
	 * bean -> 依赖于该 bean 的其他 bean 的集合（即被依赖关系，key 为被依赖的 bean，value 为依赖它的 bean 集合）。
	 * */
	private final Map<String, Set<String>> dependentBeanMap = new ConcurrentHashMap<>(64);

	/**
	 * Map between depending bean names: bean name to Set of bean names for the bean's dependencies.<br/>
	 * bean -> 该 bean 所依赖的其他 bean 的集合（反向依赖关系，key 为某个 bean，value 为它所依赖的 bean 集合）。
	 * */
	private final Map<String, Set<String>> dependenciesForBeanMap = new ConcurrentHashMap<>(64);


	@Override
	public void registerSingleton(String beanName, Object singletonObject) throws IllegalStateException {
		Assert.notNull(beanName, "Bean name must not be null");
		Assert.notNull(singletonObject, "Singleton object must not be null");
		// 使用 singletonObjects 作为锁，实现同步控制
		synchronized (this.singletonObjects) {
			// 尝试从 singletonObjects 直接获取单例对象
			Object oldObject = this.singletonObjects.get(beanName);
			// 如果对象不为空，说明之前已经注册过了，此时应该抛出错误
			if (oldObject != null) {
				throw new IllegalStateException("Could not register object [" + singletonObject +
						"] under bean name '" + beanName + "': there is already object [" + oldObject + "] bound");
			}
			// 否则 完成单例注册
			addSingleton(beanName, singletonObject);
		}
	}

	/**
	 * Add the given singleton object to the singleton cache of this factory.
	 * <p>To be called for eager registration of singletons.
	 *
	 * <p>中文说明：将已完全初始化的单例实例放入主缓存，并清理与该 bean 相关的早期引用与工厂。
	 * 该方法同步执行，保证并发场景下缓存和注册集合的一致性。
	 *
	 * @param beanName the name of the bean
	 * @param singletonObject the singleton object
	 */
	protected void addSingleton(String beanName, Object singletonObject) {
		// 使用 singletonObjects 作为锁，实现同步控制
		// 此处加锁，是为了方便没有加锁的调用方调用该方法
		synchronized (this.singletonObjects) {
			// 将完全初始化完成的bean存入map
			this.singletonObjects.put(beanName, singletonObject);
			// 移除生产bean早期实例的工厂（三级缓存）
			this.singletonFactories.remove(beanName);
			// 移除存储的早期实例（二级缓存）
			this.earlySingletonObjects.remove(beanName);
			// 将bean name放入已注册集合（按注册流程加入）
			this.registeredSingletons.add(beanName);
		}
	}

	/**
	 * Add the given singleton factory for building the specified singleton
	 * if necessary.
	 * <p>To be called for eager registration of singletons, e.g. to be able to
	 * resolve circular references.
	 *
	 * <p>中文说明：为指定 bean 注册一个延迟创建单例的工厂（三级缓存用）。当需要提前暴露早期引用以解决循环依赖时会使用该工厂。
	 * 方法保证在主缓存中不存在已完成实例时才会注册工厂，并会清理已有的早期实例。
	 *
	 * @param beanName the name of the bean
	 * @param singletonFactory the factory for the singleton object
	 */
	protected void addSingletonFactory(String beanName, ObjectFactory<?> singletonFactory) {
		Assert.notNull(singletonFactory, "Singleton factory must not be null");
		// 加锁 实现同步
		synchronized (this.singletonObjects) {
			// 如果当前singletonObjects不包含指定bean
			if (!this.singletonObjects.containsKey(beanName)) {
				// 存储该 bean 名称对应的单例工厂（用于在必要时创建早期引用）
				this.singletonFactories.put(beanName, singletonFactory);
				// 前置清理，移除可能存在的脏的早期实例
				this.earlySingletonObjects.remove(beanName);
				// 标记 bean 已进入注册流程（不代表已完成初始化）
				this.registeredSingletons.add(beanName);
			}
		}
	}

	@Override
	@Nullable
	public Object getSingleton(String beanName) {
		return getSingleton(beanName, true);
	}

	/**
	 * Return the (raw) singleton object registered under the given name.
	 * <p>Checks already instantiated singletons and also allows for an early
	 * reference to a currently created singleton (resolving a circular reference).<br/>
	 * 返回已经使用给定 bean name 注册的单例对象。当 allowEarlyReference 为 true 时，
	 * 如果该 bean 正在创建且尚未完成初始化，方法可能会通过三级/二级缓存或提供的工厂创建并返回一个早期引用（early reference），
	 * 以便在循环依赖场景中提前暴露引用；否则仅返回已完全初始化的实例或 null。
	 * @param beanName the name of the bean to look for
	 * @param allowEarlyReference whether early references should be created or not
	 * @return the registered singleton object, or {@code null} if none found
	 */
	@Nullable
	protected Object getSingleton(String beanName, boolean allowEarlyReference) {
		// Quick check for existing instance without full singleton lock
		// 先不加锁 快速检查是否存在目标单例对象
		// 从 singletonObjects 获取
		Object singletonObject = this.singletonObjects.get(beanName);
		// 如果为空并且正处于创建中 则继续获取
		// 否则，直接返回从 singletonObjects 获取到的对象
		if (singletonObject == null && isSingletonCurrentlyInCreation(beanName)) {
			// 尝试从 earlySingletonObjects 获取早期实例
			singletonObject = this.earlySingletonObjects.get(beanName);
			// 如果依然为空并且允许创建早期实例 则继续获取
			if (singletonObject == null && allowEarlyReference) {
				// 加锁 保证并发安全
				synchronized (this.singletonObjects) {
					// Consistent creation of early reference within full singleton lock
					// 重走流程，尝试获取（双重检查）
					singletonObject = this.singletonObjects.get(beanName);
					if (singletonObject == null) {
						singletonObject = this.earlySingletonObjects.get(beanName);
						if (singletonObject == null) {
							// 尝试获取 bean factory（三级缓存）
							ObjectFactory<?> singletonFactory = this.singletonFactories.get(beanName);
							// 如果存在工厂，则通过工厂创建早期引用并放入二级缓存
							if (singletonFactory != null) {
								singletonObject = singletonFactory.getObject();
								// 将创建后的早期引用放入二级缓存
								this.earlySingletonObjects.put(beanName, singletonObject);
								// 创建完成后，移除对应的单例工厂（防止重复创建）
								this.singletonFactories.remove(beanName);
							}
						}
					}
				}
			}
		}
		return singletonObject;
	}

	/**
	 * Return the (raw) singleton object registered under the given name,
	 * creating and registering a new one if none registered yet.<br/>
	 * 与受保护的 getSingleton 方法不同，此 public 版本会在必要时使用传入的 factory 创建并注册成熟的单例对象，
	 * 并且会检查工厂当前是否处于销毁状态以避免在销毁过程中创建新单例。
	 * @param beanName the name of the bean
	 * @param singletonFactory the ObjectFactory to lazily create the singleton
	 * with, if necessary
	 * @return the registered singleton object
	 */
	public Object getSingleton(String beanName, ObjectFactory<?> singletonFactory) {
		Assert.notNull(beanName, "Bean name must not be null");
		synchronized (this.singletonObjects) {
			// 尝试从 singletonObjects 获取 bean 对象
			Object singletonObject = this.singletonObjects.get(beanName);
			if (singletonObject == null) {
				// 判断当前是否处于销毁状态 如果是 则直接报错
				if (this.singletonsCurrentlyInDestruction) {
					throw new BeanCreationNotAllowedException(beanName,
							"Singleton bean creation not allowed while singletons of this factory are in destruction " +
							"(Do not request a bean from a BeanFactory in a destroy method implementation!)");
				}
				// 如果日志允许 输出当前创建的单例bean的name
				if (logger.isDebugEnabled()) {
					logger.debug("Creating shared instance of singleton bean '" + beanName + "'");
				}
				// 创建 bean 前的回调
				beforeSingletonCreation(beanName);
				// 创建一个标志位 标识当前是否创建了一个新的单例
				boolean newSingleton = false;
				// 如果 suppressedExceptions 为空，则初始化它
				boolean recordSuppressedExceptions = (this.suppressedExceptions == null);
				if (recordSuppressedExceptions) {
					this.suppressedExceptions = new LinkedHashSet<>();
				}
				try {
					// 调用外部提供的工厂创建单例
					singletonObject = singletonFactory.getObject();
					newSingleton = true;
				}
				catch (IllegalStateException ex) {
					// Has the singleton object implicitly appeared in the meantime ->
					// if yes, proceed with it since the exception indicates that state.
					// 如果已经创建了bean则继续使用  否则抛出异常
					singletonObject = this.singletonObjects.get(beanName);
					if (singletonObject == null) {
						throw ex;
					}
				}
				catch (BeanCreationException ex) {
					// 组装异常
					if (recordSuppressedExceptions) {
						for (Exception suppressedException : this.suppressedExceptions) {
							ex.addRelatedCause(suppressedException);
						}
					}
					throw ex;
				}
				finally {
					// 如果之前 suppressedExceptions 为空，则依然将其置回空
					if (recordSuppressedExceptions) {
						this.suppressedExceptions = null;
					}
					// bean 创建后的回调
					afterSingletonCreation(beanName);
				}
				// 如果标识位为 true，即新创建了一个 single bean， 则调用 addSingleton 方法，完成注册。
				if (newSingleton) {
					addSingleton(beanName, singletonObject);
				}
			}
			// 返回单例对象
			return singletonObject;
		}
	}

	/**
	 * Register an exception that happened to get suppressed during the creation of a
	 * singleton bean instance, e.g. a temporary circular reference resolution problem.
	 * <p>The default implementation preserves any given exception in this registry's
	 * collection of suppressed exceptions, up to a limit of 100 exceptions, adding
	 * them as related causes to an eventual top-level {@link BeanCreationException}.
	 *
	 * <p>中文说明：在单例创建过程中记录被抑制的异常（临时性问题，例如循环依赖处理时的异常），
	 * 这些异常会在必要时作为相关原因附加到最终抛出的 BeanCreationException 中。
	 *
	 * @param ex the Exception to register
	 * @see BeanCreationException#getRelatedCauses()
	 */
	protected void onSuppressedException(Exception ex) {
		synchronized (this.singletonObjects) {
			// 如果 suppressedExceptions 不为空，且没有超过 SUPPRESSED_EXCEPTIONS_LIMIT，则将 ex 放入 suppressedExceptions
			if (this.suppressedExceptions != null && this.suppressedExceptions.size() < SUPPRESSED_EXCEPTIONS_LIMIT) {
				this.suppressedExceptions.add(ex);
			}
		}
	}

	/**
	 * Remove the bean with the given name from the singleton cache of this factory,
	 * to be able to clean up eager registration of a singleton if creation failed.
	 * @param beanName the name of the bean
	 *
	 * <p>中文说明：从所有单例相关缓存中移除指定 bean 的记录（主缓存、工厂缓存、早期实例缓存、已注册集合），
	 * 用于在单例创建失败时进行清理。
	 *
	 * @see #getSingletonMutex()
	 */
	protected void removeSingleton(String beanName) {
		synchronized (this.singletonObjects) {
			// 从所有缓存中移除单例 bean
			this.singletonObjects.remove(beanName);
			this.singletonFactories.remove(beanName);
			this.earlySingletonObjects.remove(beanName);
			this.registeredSingletons.remove(beanName);
		}
	}

	@Override
	public boolean containsSingleton(String beanName) {
		return this.singletonObjects.containsKey(beanName);
	}

	@Override
	public String[] getSingletonNames() {
		synchronized (this.singletonObjects) {
			return StringUtils.toStringArray(this.registeredSingletons);
		}
	}

	@Override
	public int getSingletonCount() {
		synchronized (this.singletonObjects) {
			return this.registeredSingletons.size();
		}
	}


	public void setCurrentlyInCreation(String beanName, boolean inCreation) {
		// 1. 入参合法性校验：确保 beanName 不为 null，否则抛异常
		Assert.notNull(beanName, "Bean name must not be null");
		// 2. 根据 inCreation（是否正在创建）调整豁免名单：
		//    inCreation == false -> 将 beanName 加入豁免名单（跳过创建检查）
		//    inCreation == true  -> 从豁免名单移除（恢复创建检查）
		if (!inCreation) {
			this.inCreationCheckExclusions.add(beanName);
		}
		else {
			this.inCreationCheckExclusions.remove(beanName);
		}
	}

	public boolean isCurrentlyInCreation(String beanName) {
		Assert.notNull(beanName, "Bean name must not be null");
		// 仅在 inCreationCheckExclusions 不包含该 beanName 且 singletonsCurrentlyInCreation 包含时，返回 true
		return (!this.inCreationCheckExclusions.contains(beanName) && isActuallyInCreation(beanName));
	}

	/**
	 * 判断 bean 是否真的处于创建中，后续在 AbstractBeanFactory 中， 不单单判断单例 bean 处于创建中，也有可能原型 bean 处于创建中
	 * @param beanName bean 名称
	 * @return 是否正在创建
	 */
	protected boolean isActuallyInCreation(String beanName) {
		return isSingletonCurrentlyInCreation(beanName);
	}

	/**
	 * Return whether the specified singleton bean is currently in creation
	 * (within the entire factory).
	 * <p>判断当前单例 bean 是否正处于创建中。</p>
	 * @param beanName the name of the bean
	 */
	public boolean isSingletonCurrentlyInCreation(String beanName) {
		return this.singletonsCurrentlyInCreation.contains(beanName);
	}

	/**
	 * Callback before singleton creation.
	 * <p>The default implementation register the singleton as currently in creation.
	 * @param beanName the name of the singleton about to be created
	 * @see #isSingletonCurrentlyInCreation
	 */
	protected void beforeSingletonCreation(String beanName) {
		// 如果 bean 被豁免（在 inCreationCheckExclusions 中），则跳过；否则尝试将其添加到 singletonsCurrentlyInCreation
		// 如果已经存在（add 返回 false），表示正在并发创建，抛出异常
		if (!this.inCreationCheckExclusions.contains(beanName) && !this.singletonsCurrentlyInCreation.add(beanName)) {
			throw new BeanCurrentlyInCreationException(beanName);
		}
	}

	/**
	 * Callback after singleton creation.
	 * <p>The default implementation marks the singleton as not in creation anymore.
	 * @param beanName the name of the singleton that has been created
	 * @see #isSingletonCurrentlyInCreation
	 */
	protected void afterSingletonCreation(String beanName) {
		// 如果 bean 被豁免，则跳过移除操作；否则从 singletonsCurrentlyInCreation 中移除该 beanName
		// 如果移除失败（返回 false），说明状态不一致，抛出异常
		if (!this.inCreationCheckExclusions.contains(beanName) && !this.singletonsCurrentlyInCreation.remove(beanName)) {
			throw new IllegalStateException("Singleton '" + beanName + "' isn't currently in creation");
		}
	}


	/**
	 * Add the given bean to the list of disposable beans in this registry.
	 * <p>Disposable beans usually correspond to registered singletons,
	 * matching the bean name but potentially being a different instance
	 * (for example, a DisposableBean adapter for a singleton that does not
	 * naturally implement Spring's DisposableBean interface).<br/>
	 * 注册可销毁的 Bean 到容器的 disposableBeans 缓存中
	 * @param beanName the name of the bean
	 * @param bean the bean instance
	 */
	public void registerDisposableBean(String beanName, DisposableBean bean) {
		// 对 disposableBeans 加锁，保证并发安全
		synchronized (this.disposableBeans) {
			// 将 bean 名称和对应的 DisposableBean 实例存入缓存 Map
			this.disposableBeans.put(beanName, bean);
		}
	}

	/**
	 * Register a containment relationship between two beans,
	 * e.g. between an inner bean and its containing outer bean.
	 * <p>Also registers the containing bean as dependent on the contained bean
	 * in terms of destruction order.<br/>
	 * 注册包含关系（外部 bean -> 内部 bean）
	 * @param containedBeanName the name of the contained (inner) bean
	 * @param containingBeanName the name of the containing (outer) bean
	 * @see #registerDependentBean
	 */
	public void registerContainedBean(String containedBeanName, String containingBeanName) {
		synchronized (this.containedBeanMap) {
			// 获取或创建 containingBeanName 对应的内含 bean 集合
			Set<String> containedBeans =
					this.containedBeanMap.computeIfAbsent(containingBeanName, k -> new LinkedHashSet<>(8));
			// 将 containedBeanName 放入对应集合；如果已存在则直接返回（无需重复注册）
			if (!containedBeans.add(containedBeanName)) {
				return;
			}
		}
		// 注册被依赖关系：containedBeanName 被 containingBeanName 所依赖（以保证销毁时先销毁依赖者）
		registerDependentBean(containedBeanName, containingBeanName);
	}

	/**
	 * Register a dependent bean for the given bean,
	 * to be destroyed before the given bean is destroyed.<br/>
	 * 注册被依赖关系（记录谁依赖于指定 bean）
	 * @param beanName the name of the bean
	 * @param dependentBeanName the name of the dependent bean
	 */
	public void registerDependentBean(String beanName, String dependentBeanName) {
		// 计算规范名（考虑别名）
		String canonicalName = canonicalName(beanName);

		// 加锁，向 dependentBeanMap 中注册：canonicalName -> dependentBeanName
		synchronized (this.dependentBeanMap) {
			Set<String> dependentBeans =
					this.dependentBeanMap.computeIfAbsent(canonicalName, k -> new LinkedHashSet<>(8));
			// 将 dependentBeanName 放入依赖集合；如果已存在则直接返回
			if (!dependentBeans.add(dependentBeanName)) {
				return;
			}
		}
		// 加锁，注册反向依赖：dependentBeanName -> canonicalName（记录 dependentBeanName 所依赖的 bean）
		synchronized (this.dependenciesForBeanMap) {
			Set<String> dependenciesForBean =
					this.dependenciesForBeanMap.computeIfAbsent(dependentBeanName, k -> new LinkedHashSet<>(8));
			// 将 canonicalName 放入 dependentBeanName 的依赖集合中
			dependenciesForBean.add(canonicalName);
		}
	}

	/**
	 * Determine whether the specified dependent bean has been registered as
	 * dependent on the given bean or on any of its transitive dependencies.<br/>
	 * 判断 beanName 是否是 dependentBeanName 的依赖项（直接或传递性依赖）
	 * @param beanName the name of the bean to check
	 * @param dependentBeanName the name of the dependent bean
	 * @since 4.0
	 */
	protected boolean isDependent(String beanName, String dependentBeanName) {
		synchronized (this.dependentBeanMap) {
			return isDependent(beanName, dependentBeanName, null);
		}
	}

	private boolean isDependent(String beanName, String dependentBeanName, @Nullable Set<String> alreadySeen) {
		// alreadySeen 默认为空，递归调用时用于防止循环
		if (alreadySeen != null && alreadySeen.contains(beanName)) {
			return false;
		}
		// 计算规范名
		String canonicalName = canonicalName(beanName);
		// 获取依赖于 'beanName' 的 bean 集合
		Set<String> dependentBeans = this.dependentBeanMap.get(canonicalName);
		// 如果为空 直接返回 false
		if (dependentBeans == null) {
			return false;
		}
		// 如果集合包含 dependentBeanName，则存在依赖关系
		if (dependentBeans.contains(dependentBeanName)) {
			return true;
		}
		// 否则递归检查该集合中的传递依赖
		for (String transitiveDependency : dependentBeans) {
			if (alreadySeen == null) {
				alreadySeen = new HashSet<>();
			}
			alreadySeen.add(beanName);
			if (isDependent(transitiveDependency, dependentBeanName, alreadySeen)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Determine whether a dependent bean has been registered for the given name.<br/>
	 * 判断是否有其他 bean 依赖于指定 bean
	 * @param beanName the name of the bean to check
	 */
	protected boolean hasDependentBean(String beanName) {
		return this.dependentBeanMap.containsKey(beanName);
	}

	/**
	 * Return the names of all beans which depend on the specified bean, if any.<hr/>
	 * 获取依赖于指定 bean 的所有 bean 名称
	 * @param beanName the name of the bean
	 * @return the array of dependent bean names, or an empty array if none
	 */
	public String[] getDependentBeans(String beanName) {
		Set<String> dependentBeans = this.dependentBeanMap.get(beanName);
		if (dependentBeans == null) {
			return new String[0];
		}
		// 加锁 避免方法调用过程中发生并发变更
		synchronized (this.dependentBeanMap) {
			return StringUtils.toStringArray(dependentBeans);
		}
	}

	/**
	 * Return the names of all beans that the specified bean depends on, if any.<hr/>
	 * 获取指定 bean 所依赖的所有 bean 名称
	 * @param beanName the name of the bean
	 * @return the array of names of beans which the bean depends on,
	 * or an empty array if none
	 */
	public String[] getDependenciesForBean(String beanName) {
		Set<String> dependenciesForBean = this.dependenciesForBeanMap.get(beanName);
		if (dependenciesForBean == null) {
			return new String[0];
		}
		synchronized (this.dependenciesForBeanMap) {
			return StringUtils.toStringArray(dependenciesForBean);
		}
	}

	public void destroySingletons() {
		// 打印日志 如果允许
		if (logger.isTraceEnabled()) {
			logger.trace("Destroying singletons in " + this);
		}
		// 加锁 并标记进入销毁状态
		synchronized (this.singletonObjects) {
			this.singletonsCurrentlyInDestruction = true;
		}

		// 获取所有需要执行销毁操作的 bean 数组
		String[] disposableBeanNames;
		synchronized (this.disposableBeans) {
			disposableBeanNames = StringUtils.toStringArray(this.disposableBeans.keySet());
		}
		for (int i = disposableBeanNames.length - 1; i >= 0; i--) {
			// 逆序销毁
			destroySingleton(disposableBeanNames[i]);
		}

		// 清空 bean 的关系缓存
		this.containedBeanMap.clear();
		this.dependentBeanMap.clear();
		this.dependenciesForBeanMap.clear();

		// 清空单例缓存
		clearSingletonCache();
	}

	/**
	 * Clear all cached singleton instances in this registry.
	 * @since 4.3.15
	 */
	protected void clearSingletonCache() {
		synchronized (this.singletonObjects) {
			this.singletonObjects.clear();
			this.singletonFactories.clear();
			this.earlySingletonObjects.clear();
			this.registeredSingletons.clear();
			this.singletonsCurrentlyInDestruction = false;
		}
	}

	/**
	 * Destroy the given bean. Delegates to {@code destroyBean}
	 * if a corresponding disposable bean instance is found.
	 * @param beanName the name of the bean
	 * @see #destroyBean
	 */
	public void destroySingleton(String beanName) {
		// Remove a registered singleton of the given name, if any.
		// 从当前注册表中移除单例 bean
		removeSingleton(beanName);

		// Destroy the corresponding DisposableBean instance.
		DisposableBean disposableBean;
		synchronized (this.disposableBeans) {
			disposableBean = (DisposableBean) this.disposableBeans.remove(beanName);
		}
		destroyBean(beanName, disposableBean);
	}

	/**
	 * Destroy the given bean. Must destroy beans that depend on the given
	 * bean before the bean itself. Should not throw any exceptions.
	 * @param beanName the name of the bean
	 * @param bean the bean instance to destroy
	 *
	 * <p>中文说明：销毁指定 bean。先销毁依赖于该 bean 的其他 bean，再销毁自身，并清理包含关系与依赖映射。
	 * 此方法应尽量捕获并记录异常，不应中断整体销毁流程。
	 */
	protected void destroyBean(String beanName, @Nullable DisposableBean bean) {
		// Trigger destruction of dependent beans first...
		Set<String> dependencies;
		// 获取依赖于 ‘beanName’ 的 bean 集合（即需要先于 beanName 被销毁的那些 bean）
		synchronized (this.dependentBeanMap) {
			// Within full synchronization in order to guarantee a disconnected Set
			dependencies = this.dependentBeanMap.remove(beanName);
		}
		if (dependencies != null) {
			if (logger.isTraceEnabled()) {
				logger.trace("Retrieved dependent beans for bean '" + beanName + "': " + dependencies);
			}
			// 遍历并销毁依赖于 'beanName' 的 bean（先销毁依赖者）
			for (String dependentBeanName : dependencies) {
				destroySingleton(dependentBeanName);
			}
		}

		// Actually destroy the bean now...
		// 开始真正的销毁 bean
		if (bean != null) {
			try {
				// 调用 destroy 方法 （DisposableBean 接口需要实现的方法）
				bean.destroy();
			}
			catch (Throwable ex) {
				// 处理销毁产生的异常：记录日志但不中断整体销毁流程
				if (logger.isWarnEnabled()) {
					logger.warn("Destruction of bean with name '" + beanName + "' threw an exception", ex);
				}
			}
		}

		// Trigger destruction of contained beans...
		// 销毁被该 bean 包含的内部 bean
		Set<String> containedBeans;
		synchronized (this.containedBeanMap) {
			// Within full synchronization in order to guarantee a disconnected Set
			containedBeans = this.containedBeanMap.remove(beanName);
		}
		if (containedBeans != null) {
			for (String containedBeanName : containedBeans) {
				destroySingleton(containedBeanName);
			}
		}

		// Remove destroyed bean from other beans' dependencies.
		// 清理其他 bean 的依赖集合中对 beanName 的引用：遍历 dependentBeanMap，将所有依赖集合中的 beanName 移除，
		// 若某个依赖集合因此变空，则将对应的 entry 一并移除。
		synchronized (this.dependentBeanMap) {
			for (Iterator<Map.Entry<String, Set<String>>> it = this.dependentBeanMap.entrySet().iterator(); it.hasNext();) {
				Map.Entry<String, Set<String>> entry = it.next();
				Set<String> dependenciesToClean = entry.getValue();
				dependenciesToClean.remove(beanName);
				if (dependenciesToClean.isEmpty()) {
					it.remove();
				}
			}
		}

		// Remove destroyed bean's prepared dependency information.
		// 移除 beanName 在 dependenciesForBeanMap 中记录的依赖信息（beanName -> 它所依赖的 bean 集合）
		this.dependenciesForBeanMap.remove(beanName);
	}

	/**
	 * Exposes the singleton mutex to subclasses and external collaborators.
	 * <p>Subclasses should synchronize on the given Object if they perform
	 * any sort of extended singleton creation phase. In particular, subclasses
	 * should <i>not</i> have their own mutexes involved in singleton creation,
	 * to avoid the potential for deadlocks in lazy-init situations.
	 */
	@Override
	public final Object getSingletonMutex() {
		// 获取单例的锁对象
		return this.singletonObjects;
	}

}
