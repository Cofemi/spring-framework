/*
 * Copyright 2002-2017 the original author or authors.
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

package org.springframework.beans.factory.config;

import java.util.Iterator;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.lang.Nullable;

/**
 * Configuration interface to be implemented by most listable bean factories.
 * In addition to {@link ConfigurableBeanFactory}, it provides facilities to
 * analyze and modify bean definitions, and to pre-instantiate singletons.
 *
 * <p>This subinterface of {@link org.springframework.beans.factory.BeanFactory}
 * is not meant to be used in normal application code: Stick to
 * {@link org.springframework.beans.factory.BeanFactory} or
 * {@link org.springframework.beans.factory.ListableBeanFactory} for typical
 * use cases. This interface is just meant to allow for framework-internal
 * plug'n'play even when needing access to bean factory configuration methods.
 *
 * <p>
 * <b>【接口作用】</b><br>
 * 这是大多数可列举型 Bean 工厂需要实现的配置接口，它集成了三个核心父接口的能力：
 * <ul>
 *   <li>{@link ListableBeanFactory} - 提供批量枚举和查询 Bean 的能力</li>
 *   <li>{@link AutowireCapableBeanFactory} - 提供对外部 Bean 实例的自动装配能力</li>
 *   <li>{@link ConfigurableBeanFactory} - 提供 Bean 工厂的配置和管理能力</li>
 * </ul>
 * </p>
 *
 * <p>
 * <b>【相较于父接口的额外功能】</b><br>
 * 在继承父接口的基础上，本接口额外提供了以下关键能力：
 * <ul>
 *   <li><b>依赖忽略机制</b> - 通过 {@link #ignoreDependencyType} 和 {@link #ignoreDependencyInterface}
 *       控制哪些类型或接口不参与自动装配</li>
 *   <li><b>可解析依赖注册</b> - 通过 {@link #registerResolvableDependency} 为特殊依赖类型（如 ApplicationContext）
 *       注册固定的自动装配值</li>
 *   <li><b>自动装配候选判定</b> - 通过 {@link #isAutowireCandidate} 判断指定 Bean 是否适合作为自动装配的候选者</li>
 *   <li><b>Bean 定义访问</b> - 通过 {@link #getBeanDefinition} 获取可修改的 Bean 定义对象，
 *       用于 BeanFactoryPostProcessor 等场景</li>
 *   <li><b>Bean 名称迭代器</b> - 通过 {@link #getBeanNamesIterator} 获取所有 Bean 名称的统一视图</li>
 *   <li><b>元数据缓存管理</b> - 通过 {@link #clearMetadataCache} 清理合并后的 Bean 定义缓存</li>
 *   <li><b>配置冻结机制</b> - 通过 {@link #freezeConfiguration} 和 {@link #isConfigurationFrozen}
 *       冻结 Bean 定义以优化性能</li>
 *   <li><b>单例预实例化</b> - 通过 {@link #preInstantiateSingletons} 在工厂启动时批量初始化非延迟加载的单例 Bean</li>
 * </ul>
 * </p>
 *
 * <p>
 * <b>【使用场景】</b><br>
 * 此接口主要用于框架内部，例如在 ApplicationContext 的刷新过程中，用于：
 * <ul>
 *   <li>执行 BeanFactoryPostProcessor 来修改 Bean 定义</li>
 *   <li>注册特殊的可解析依赖（如 ApplicationContext 本身）</li>
 *   <li>冻结配置并预实例化所有单例 Bean</li>
 * </ul>
 * 应用代码通常不应直接使用此接口，而应使用 BeanFactory 或 ListableBeanFactory。
 * </p>
 *
 * @author Juergen Hoeller
 * @since 03.11.2003
 * @see org.springframework.context.support.AbstractApplicationContext#getBeanFactory()
 */
public interface ConfigurableListableBeanFactory
		extends ListableBeanFactory, AutowireCapableBeanFactory, ConfigurableBeanFactory {

	/**
	 * Ignore the given dependency type for autowiring:
	 * for example, String. Default is none.
	 * <p>
	 * 忽略指定的依赖类型，使其不参与自动装配。
	 * 例如，可以忽略 String 类型以避免字符串类型的属性被自动装配。默认不忽略任何类型。
	 * </p>
	 * @param type the dependency type to ignore
	 */
	void ignoreDependencyType(Class<?> type);

	/**
	 * Ignore the given dependency interface for autowiring.
	 * <p>This will typically be used by application contexts to register
	 * dependencies that are resolved in other ways, like BeanFactory through
	 * BeanFactoryAware or ApplicationContext through ApplicationContextAware.
	 * <p>By default, only the BeanFactoryAware interface is ignored.
	 * For further types to ignore, invoke this method for each type.
	 * <p>
	 * 忽略指定的依赖接口，使其不参与自动装配。
	 * 这通常用于应用上下文注册那些通过其他方式解析的依赖，例如通过 BeanFactoryAware
	 * 获取 BeanFactory，或通过 ApplicationContextAware 获取 ApplicationContext。
	 * 默认情况下，只有 BeanFactoryAware 接口被忽略。如需忽略更多类型，需为每个类型调用此方法。
	 * </p>
	 * @param ifc the dependency interface to ignore
	 * @see org.springframework.beans.factory.BeanFactoryAware
	 * @see org.springframework.context.ApplicationContextAware
	 */
	void ignoreDependencyInterface(Class<?> ifc);

	/**
	 * Register a special dependency type with corresponding autowired value.
	 * <p>This is intended for factory/context references that are supposed
	 * to be autowirable but are not defined as beans in the factory:
	 * e.g. a dependency of type ApplicationContext resolved to the
	 * ApplicationContext instance that the bean is living in.
	 * <p>Note: There are no such default types registered in a plain BeanFactory,
	 * not even for the BeanFactory interface itself.
	 * <p>
	 * 为特殊的依赖类型注册对应的自动装配值。
	 * 这用于注册那些应该能被自动装配但并未在工厂中定义为 Bean 的工厂/上下文引用：
	 * 例如，将 ApplicationContext 类型的依赖解析为 Bean 所在的 ApplicationContext 实例。
	 * 注意：在普通的 BeanFactory 中没有默认注册此类类型，即使是 BeanFactory 接口本身也没有。
	 * </p>
	 * @param dependencyType the dependency type to register. This will typically
	 * be a base interface such as BeanFactory, with extensions of it resolved
	 * as well if declared as an autowiring dependency (e.g. ListableBeanFactory),
	 * as long as the given value actually implements the extended interface.
	 * @param autowiredValue the corresponding autowired value. This may also be an
	 * implementation of the {@link org.springframework.beans.factory.ObjectFactory}
	 * interface, which allows for lazy resolution of the actual target value.
	 */
	void registerResolvableDependency(Class<?> dependencyType, @Nullable Object autowiredValue);

	/**
	 * Determine whether the specified bean qualifies as an autowire candidate,
	 * to be injected into other beans which declare a dependency of matching type.
	 * <p>This method checks ancestor factories as well.
	 * <p>
	 * 判断指定的 Bean 是否符合自动装配候选条件，以便注入到声明了匹配类型依赖的其他 Bean 中。
	 * 此方法也会检查祖先工厂。
	 * </p>
	 * @param beanName the name of the bean to check
	 * @param descriptor the descriptor of the dependency to resolve
	 * @return whether the bean should be considered as autowire candidate
	 * @throws NoSuchBeanDefinitionException if there is no bean with the given name
	 */
	boolean isAutowireCandidate(String beanName, DependencyDescriptor descriptor)
			throws NoSuchBeanDefinitionException;

	/**
	 * Return the registered BeanDefinition for the specified bean, allowing access
	 * to its property values and constructor argument value (which can be
	 * modified during bean factory post-processing).
	 * <p>A returned BeanDefinition object should not be a copy but the original
	 * definition object as registered in the factory. This means that it should
	 * be castable to a more specific implementation type, if necessary.
	 * <p><b>NOTE:</b> This method does <i>not</i> consider ancestor factories.
	 * It is only meant for accessing local bean definitions of this factory.
	 * <p>
	 * 返回指定 Bean 已注册的 BeanDefinition，允许访问其属性值和构造函数参数值（可在 Bean 工厂后置处理期间修改）。
	 * 返回的 BeanDefinition 对象不应是副本，而应是在工厂中注册的原始定义对象。
	 * 这意味着如有必要，它应能转换为更具体的实现类型。
	 * <b>注意：</b>此方法<i>不会</i>考虑祖先工厂。它仅用于访问当前工厂的本地 Bean 定义。
	 * </p>
	 * @param beanName the name of the bean
	 * @return the registered BeanDefinition
	 * @throws NoSuchBeanDefinitionException if there is no bean with the given name
	 * defined in this factory
	 */
	BeanDefinition getBeanDefinition(String beanName) throws NoSuchBeanDefinitionException;

	/**
	 * Return a unified view over all bean names managed by this factory.
	 * <p>Includes bean definition names as well as names of manually registered
	 * singleton instances, with bean definition names consistently coming first,
	 * analogous to how type/annotation specific retrieval of bean names works.
	 * <p>
	 * 返回由当前工厂管理的所有 Bean 名称的统一视图。
	 * 包括 Bean 定义名称以及手动注册的单例实例名称，其中 Bean 定义名称始终排在前面，
	 * 与按类型/注解检索 Bean 名称的工作方式类似。
	 * </p>
	 * @return the composite iterator for the bean names view
	 * @since 4.1.2
	 * @see #containsBeanDefinition
	 * @see #registerSingleton
	 * @see #getBeanNamesForType
	 * @see #getBeanNamesForAnnotation
	 */
	Iterator<String> getBeanNamesIterator();

	/**
	 * Clear the merged bean definition cache, removing entries for beans
	 * which are not considered eligible for full metadata caching yet.
	 * <p>Typically triggered after changes to the original bean definitions,
	 * e.g. after applying a {@link BeanFactoryPostProcessor}. Note that metadata
	 * for beans which have already been created at this point will be kept around.
	 * <p>
	 * 清除合并后的 Bean 定义缓存，移除那些尚不符合完整元数据缓存条件的 Bean 的条目。
	 * 通常在原始 Bean 定义发生更改后触发，例如应用 {@link BeanFactoryPostProcessor} 之后。
	 * 注意，此时已创建的 Bean 的元数据将被保留。
	 * </p>
	 * @since 4.2
	 * @see #getBeanDefinition
	 * @see #getMergedBeanDefinition
	 */
	void clearMetadataCache();

	/**
	 * Freeze all bean definitions, signalling that the registered bean definitions
	 * will not be modified or post-processed any further.
	 * <p>This allows the factory to aggressively cache bean definition metadata.
	 * <p>
	 * 冻结所有 Bean 定义，表示已注册的 Bean 定义不会再被修改或进一步后置处理。
	 * 这允许工厂积极地缓存 Bean 定义元数据以提升性能。
	 * </p>
	 */
	void freezeConfiguration();

	/**
	 * Return whether this factory's bean definitions are frozen,
	 * i.e. are not supposed to be modified or post-processed any further.
	 * <p>
	 * 返回当前工厂的 Bean 定义是否已被冻结，即不应再被修改或进一步后置处理。
	 * </p>
	 * @return {@code true} if the factory's configuration is considered frozen
	 */
	boolean isConfigurationFrozen();

	/**
	 * Ensure that all non-lazy-init singletons are instantiated, also considering
	 * {@link org.springframework.beans.factory.FactoryBean FactoryBeans}.
	 * Typically invoked at the end of factory setup, if desired.
	 * <p>
	 * 确保所有非延迟加载的单例 Bean 都被实例化，同时也会考虑 {@link org.springframework.beans.factory.FactoryBean}。
	 * 如需要，通常在工厂设置的最后阶段调用此方法。
	 * </p>
	 * @throws BeansException if one of the singleton beans could not be created.
	 * Note: This may have left the factory with some beans already initialized!
	 * Call {@link #destroySingletons()} for full cleanup in this case.
	 * @see #destroySingletons()
	 */
	void preInstantiateSingletons() throws BeansException;

}
