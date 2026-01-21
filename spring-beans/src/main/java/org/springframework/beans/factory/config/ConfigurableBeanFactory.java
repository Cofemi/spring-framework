/*
 * Copyright 2002-2018 the original author or authors.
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

import java.beans.PropertyEditor;
import java.security.AccessControlContext;

import org.springframework.beans.PropertyEditorRegistrar;
import org.springframework.beans.PropertyEditorRegistry;
import org.springframework.beans.TypeConverter;
import org.springframework.beans.factory.BeanDefinitionStoreException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.HierarchicalBeanFactory;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.core.convert.ConversionService;
import org.springframework.lang.Nullable;
import org.springframework.util.StringValueResolver;

/**
 * Configuration interface to be implemented by most bean factories. Provides
 * facilities to configure a bean factory, in addition to the bean factory
 * client methods in the {@link org.springframework.beans.factory.BeanFactory}
 * interface.
 *
 * <p>This bean factory interface is not meant to be used in normal application
 * code: Stick to {@link org.springframework.beans.factory.BeanFactory} or
 * {@link org.springframework.beans.factory.ListableBeanFactory} for typical
 * needs. This extended interface is just meant to allow for framework-internal
 * plug'n'play and for special access to bean factory configuration methods.
 *
 * <p>
 * 该接口为大多数Bean工厂提供配置能力，扩展了BeanFactory的基础功能，允许对Bean工厂进行高级配置和管理。
 * </p>
 * <p>
 * 通常不建议在应用代码中直接使用此接口，推荐使用BeanFactory或ListableBeanFactory满足常规需求。
 * </p>
 * <p>
 * 该接口主要用于框架内部扩展和特殊场景下对Bean工厂配置方法的访问。
 * </p>
 * <p>
 * 支持作用域注册、父工厂设置、类型转换、属性编辑器、BeanPostProcessor、Scope、别名、依赖关系、销毁等高级特性。
 * </p>
 *
 * @author Juergen Hoeller
 * @since 03.11.2003
 * @see org.springframework.beans.factory.BeanFactory
 * @see org.springframework.beans.factory.ListableBeanFactory
 * @see ConfigurableListableBeanFactory
 */
public interface ConfigurableBeanFactory extends HierarchicalBeanFactory, SingletonBeanRegistry {

	/**
	 * Scope identifier for the standard singleton scope: "singleton".
	 * Custom scopes can be added via {@code registerScope}.
	 * <p>
	 * 标准单例作用域标识符："singleton"。可通过registerScope注册自定义作用域。
	 * </p>
	 * @see #registerScope
	 */
	String SCOPE_SINGLETON = "singleton";

	/**
	 * Scope identifier for the standard prototype scope: "prototype".
	 * Custom scopes can be added via {@code registerScope}.
	 * <p>
	 * 标准原型作用域标识符："prototype"。可通过registerScope注册自定义作用域。
	 * </p>
	 * @see #registerScope
	 */
	String SCOPE_PROTOTYPE = "prototype";


	/**
	 * Set the parent of this bean factory.
	 * <p>
	 * 设置当前BeanFactory的父工厂。父工厂一旦设置不可更改。
	 * </p>
	 * @param parentBeanFactory the parent BeanFactory
	 * @throws IllegalStateException if this factory is already associated with
	 * a parent BeanFactory
	 * @see #getParentBeanFactory()
	 */
	void setParentBeanFactory(BeanFactory parentBeanFactory) throws IllegalStateException;

	/**
	 * Set the class loader to use for loading bean classes.
	 * Default is the thread context class loader.
	 * <p>
	 * 设置用于加载Bean类的ClassLoader。默认使用线程上下文ClassLoader。
	 * </p>
	 * @param beanClassLoader the class loader to use, or {@code null} to suggest the default class loader
	 */
	void setBeanClassLoader(@Nullable ClassLoader beanClassLoader);

	/**
	 * Return this factory's class loader for loading bean classes
	 * (only {@code null} if even the system ClassLoader isn't accessible).
	 * <p>
	 * 获取用于加载Bean类的ClassLoader。
	 * </p>
	 * @return 当前工厂的ClassLoader，若不可访问则为null
	 * @see org.springframework.util.ClassUtils#forName(String, ClassLoader)
	 */
	@Nullable
	ClassLoader getBeanClassLoader();

	/**
	 * Specify a temporary ClassLoader to use for type matching purposes.
	 * Default is none, simply using the standard bean ClassLoader.
	 * <p>A temporary ClassLoader is usually just specified if
	 * <i>load-time weaving</i> is involved, to make sure that actual bean
	 * classes are loaded as lazily as possible. The temporary loader is
	 * then removed once the BeanFactory completes its bootstrap phase.
	 * <p>
	 * 指定用于类型匹配的临时ClassLoader，通常用于加载时织入场景，BeanFactory启动后会移除。
	 * </p>
	 * @param tempClassLoader 临时ClassLoader
	 * @since 2.5
	 */
	void setTempClassLoader(@Nullable ClassLoader tempClassLoader);

	/**
	 * Return the temporary ClassLoader to use for type matching purposes,
	 * if any.
	 * <p>
	 * 获取用于类型匹配的临时ClassLoader。
	 * </p>
	 * @return 临时ClassLoader，若无则为null
	 * @since 2.5
	 */
	@Nullable
	ClassLoader getTempClassLoader();

	/**
	 * Set whether to cache bean metadata such as given bean definitions
	 * (in merged fashion) and resolved bean classes. Default is on.
	 * <p>Turn this flag off to enable hot-refreshing of bean definition objects
	 * and in particular bean classes. If this flag is off, any creation of a bean
	 * instance will re-query the bean class loader for newly resolved classes.
	 * <p>
	 * 设置是否缓存Bean元数据（如合并后的定义和已解析的类），默认开启。关闭后可支持热刷新。
	 * </p>
	 * @param cacheBeanMetadata 是否缓存元数据
	 */
	void setCacheBeanMetadata(boolean cacheBeanMetadata);

	/**
	 * Return whether to cache bean metadata such as given bean definitions
	 * (in merged fashion) and resolved bean classes.
	 * <p>
	 * 是否缓存Bean元数据（如合并后的定义和已解析的类）。
	 * </p>
	 * @return 是否缓存元数据
	 */
	boolean isCacheBeanMetadata();

	/**
	 * Specify the resolution strategy for expressions in bean definition values.
	 * <p>There is no expression support active in a BeanFactory by default.
	 * An ApplicationContext will typically set a standard expression strategy
	 * here, supporting "#{...}" expressions in a Unified EL compatible style.
	 * <p>
	 * 指定Bean定义值中的表达式解析策略，默认无表达式支持，通常由ApplicationContext设置。
	 * </p>
	 * @param resolver 表达式解析器
	 * @since 3.0
	 */
	void setBeanExpressionResolver(@Nullable BeanExpressionResolver resolver);

	/**
	 * Return the resolution strategy for expressions in bean definition values.
	 * <p>
	 * 获取Bean定义值的表达式解析策略。
	 * </p>
	 * @return 表达式解析器
	 * @since 3.0
	 */
	@Nullable
	BeanExpressionResolver getBeanExpressionResolver();

	/**
	 * Specify a Spring 3.0 ConversionService to use for converting
	 * property values, as an alternative to JavaBeans PropertyEditors.
	 * <p>
	 * 指定用于属性值转换的ConversionService，替代传统PropertyEditor。
	 * </p>
	 * @param conversionService 转换服务
	 * @since 3.0
	 */
	void setConversionService(@Nullable ConversionService conversionService);

	/**
	 * Return the associated ConversionService, if any.
	 * <p>
	 * 获取关联的ConversionService。
	 * </p>
	 * @return 转换服务
	 * @since 3.0
	 */
	@Nullable
	ConversionService getConversionService();

	/**
	 * Add a PropertyEditorRegistrar to be applied to all bean creation processes.
	 * <p>Such a registrar creates new PropertyEditor instances and registers them
	 * on the given registry, fresh for each bean creation attempt. This avoids
	 * the need for synchronization on custom editors; hence, it is generally
	 * preferable to use this method instead of {@link #registerCustomEditor}.
	 * <p>
	 * 添加PropertyEditorRegistrar，用于所有Bean创建过程，推荐优先使用此方法。
	 * </p>
	 * @param registrar 属性编辑器注册器
	 */
	void addPropertyEditorRegistrar(PropertyEditorRegistrar registrar);

	/**
	 * Register the given custom property editor for all properties of the
	 * given type. To be invoked during factory configuration.
	 * <p>Note that this method will register a shared custom editor instance;
	 * access to that instance will be synchronized for thread-safety. It is
	 * generally preferable to use {@link #addPropertyEditorRegistrar} instead
	 * of this method, to avoid for the need for synchronization on custom editors.
	 * <p>
	 * 注册指定类型的自定义属性编辑器，通常在工厂配置期间调用。
	 * </p>
	 * @param requiredType 属性类型
	 * @param propertyEditorClass 属性编辑器类
	 */
	void registerCustomEditor(Class<?> requiredType, Class<? extends PropertyEditor> propertyEditorClass);

	/**
	 * Initialize the given PropertyEditorRegistry with the custom editors
	 * that have been registered with this BeanFactory.
	 * <p>
	 * 初始化PropertyEditorRegistry，注册所有自定义属性编辑器。
	 * </p>
	 * @param registry 属性编辑器注册表
	 */
	void copyRegisteredEditorsTo(PropertyEditorRegistry registry);

	/**
	 * Set a custom type converter that this BeanFactory should use for converting
	 * bean property values, constructor argument values, etc.
	 * <p>This will override the default PropertyEditor mechanism and hence make
	 * any custom editors or custom editor registrars irrelevant.
	 * <p>
	 * 设置自定义类型转换器，覆盖默认PropertyEditor机制。
	 * </p>
	 * @param typeConverter 类型转换器
	 * @since 2.5
	 * @see #addPropertyEditorRegistrar
	 * @see #registerCustomEditor
	 */
	void setTypeConverter(TypeConverter typeConverter);

	/**
	 * Obtain a type converter as used by this BeanFactory. This may be a fresh
	 * instance for each call, since TypeConverters are usually <i>not</i> thread-safe.
	 * <p>If the default PropertyEditor mechanism is active, the returned
	 * TypeConverter will be aware of all custom editors that have been registered.
	 * <p>
	 * 获取当前BeanFactory使用的类型转换器，可能每次调用返回新实例。
	 * </p>
	 * @return 类型转换器
	 * @since 2.5
	 */
	TypeConverter getTypeConverter();

	/**
	 * Add a String resolver for embedded values such as annotation attributes.
	 * <p>
	 * 添加嵌入值解析器，用于解析注解属性等嵌入值。
	 * </p>
	 * @param valueResolver 字符串解析器
	 * @since 3.0
	 */
	void addEmbeddedValueResolver(StringValueResolver valueResolver);

	/**
	 * Determine whether an embedded value resolver has been registered with this
	 * bean factory, to be applied through {@link #resolveEmbeddedValue(String)}.
	 * <p>
	 * 判断是否已注册嵌入值解析器。
	 * </p>
	 * @return 是否已注册嵌入值解析器
	 * @since 4.3
	 */
	boolean hasEmbeddedValueResolver();

	/**
	 * Resolve the given embedded value, e.g. an annotation attribute.
	 * <p>
	 * 解析嵌入值（如注解属性），返回解析后的结果。
	 * </p>
	 * @param value 待解析的值
	 * @return 解析后的值（可能与原值相同）
	 * @since 3.0
	 */
	@Nullable
	String resolveEmbeddedValue(String value);

	/**
	 * Add a new BeanPostProcessor that will get applied to beans created
	 * by this factory. To be invoked during factory configuration.
	 * <p>Note: Post-processors submitted here will be applied in the order of
	 * registration; any ordering semantics expressed through implementing the
	 * {@link org.springframework.core.Ordered} interface will be ignored. Note
	 * that autodetected post-processors (e.g. as beans in an ApplicationContext)
	 * will always be applied after programmatically registered ones.
	 * <p>
	 * 添加BeanPostProcessor，按注册顺序应用于所有Bean创建过程。
	 * </p>
	 * @param beanPostProcessor Bean后置处理器
	 */
	void addBeanPostProcessor(BeanPostProcessor beanPostProcessor);

	/**
	 * Return the current number of registered BeanPostProcessors, if any.
	 * <p>
	 * 获取当前已注册的BeanPostProcessor数量。
	 * </p>
	 * @return BeanPostProcessor数量
	 */
	int getBeanPostProcessorCount();

	/**
	 * Register the given scope, backed by the given Scope implementation.
	 * <p>
	 * 注册指定名称的Scope及其实现。
	 * </p>
	 * @param scopeName 作用域标识符
	 * @param scope Scope实现
	 */
	void registerScope(String scopeName, Scope scope);

	/**
	 * Return the names of all currently registered scopes.
	 * <p>This will only return the names of explicitly registered scopes.
	 * Built-in scopes such as "singleton" and "prototype" won't be exposed.
	 * <p>
	 * 获取当前已注册的所有Scope名称，仅返回显式注册的Scope。
	 * </p>
	 * @return Scope名称数组，无则返回空数组
	 * @see #registerScope
	 */
	String[] getRegisteredScopeNames();

	/**
	 * Return the Scope implementation for the given scope name, if any.
	 * <p>This will only return explicitly registered scopes.
	 * Built-in scopes such as "singleton" and "prototype" won't be exposed.
	 * <p>
	 * 获取指定名称的Scope实现，仅返回显式注册的Scope。
	 * </p>
	 * @param scopeName 作用域名称
	 * @return Scope实现，若无则为null
	 * @see #registerScope
	 */
	@Nullable
	Scope getRegisteredScope(String scopeName);

	/**
	 * Provides a security access control context relevant to this factory.
	 * <p>
	 * 获取与当前工厂相关的安全访问控制上下文。
	 * </p>
	 * @return 适用的AccessControlContext（不为null）
	 * @since 3.0
	 */
	AccessControlContext getAccessControlContext();

	/**
	 * Copy all relevant configuration from the given other factory.
	 * <p>Should include all standard configuration settings as well as
	 * BeanPostProcessors, Scopes, and factory-specific internal settings.
	 * Should not include any metadata of actual bean definitions,
	 * such as BeanDefinition objects and bean name aliases.
	 * <p>
	 * 复制所有相关配置（如BeanPostProcessor、Scope等），不包括Bean定义元数据和别名。
	 * </p>
	 * @param otherFactory 源BeanFactory
	 */
	void copyConfigurationFrom(ConfigurableBeanFactory otherFactory);

	/**
	 * Given a bean name, create an alias. We typically use this method to
	 * support names that are illegal within XML ids (used for bean names).
	 * <p>Typically invoked during factory configuration, but can also be
	 * used for runtime registration of aliases. Therefore, a factory
	 * implementation should synchronize alias access.
	 * <p>
	 * 为指定Bean名称创建别名，支持XML不合法的名称。可用于运行时注册，需保证同步。
	 * </p>
	 * @param beanName Bean的规范名称
	 * @param alias 要注册的别名
	 * @throws BeanDefinitionStoreException 如果别名已被占用
	 */
	void registerAlias(String beanName, String alias) throws BeanDefinitionStoreException;

	/**
	 * Resolve all alias target names and aliases registered in this
	 * factory, applying the given StringValueResolver to them.
	 * <p>The value resolver may for example resolve placeholders
	 * in target bean names and even in alias names.
	 * <p>
	 * 解析所有已注册的别名及目标名称，应用指定的StringValueResolver。
	 * </p>
	 * @param valueResolver 字符串值解析器
	 * @since 2.5
	 */
	void resolveAliases(StringValueResolver valueResolver);

	/**
	 * Return a merged BeanDefinition for the given bean name,
	 * merging a child bean definition with its parent if necessary.
	 * Considers bean definitions in ancestor factories as well.
	 * <p>
	 * 获取指定Bean名称的合并BeanDefinition，必要时合并父子定义，包含祖先工厂定义。
	 * </p>
	 * @param beanName Bean名称
	 * @return 合并后的BeanDefinition
	 * @throws NoSuchBeanDefinitionException 如果没有对应的Bean定义
	 * @since 2.5
	 */
	BeanDefinition getMergedBeanDefinition(String beanName) throws NoSuchBeanDefinitionException;

	/**
	 * Determine whether the bean with the given name is a FactoryBean.
	 * <p>
	 * 判断指定名称的Bean是否为FactoryBean。
	 * </p>
	 * @param name Bean名称
	 * @return 是否为FactoryBean（false表示存在但不是FactoryBean）
	 * @throws NoSuchBeanDefinitionException 如果没有对应的Bean
	 * @since 2.5
	 */
	boolean isFactoryBean(String name) throws NoSuchBeanDefinitionException;

	/**
	 * Explicitly control the current in-creation status of the specified bean.
	 * For container-internal use only.
	 * <p>
	 * 显式控制指定Bean的创建状态，仅供容器内部使用。
	 * </p>
	 * @param beanName Bean名称
	 * @param inCreation 是否正在创建
	 * @since 3.1
	 */
	void setCurrentlyInCreation(String beanName, boolean inCreation);

	/**
	 * Determine whether the specified bean is currently in creation.
	 * <p>
	 * 判断指定Bean当前是否处于创建中。
	 * </p>
	 * @param beanName Bean名称
	 * @return 是否正在创建
	 * @since 2.5
	 */
	boolean isCurrentlyInCreation(String beanName);

	/**
	 * Register a dependent bean for the given bean,
	 * to be destroyed before the given bean is destroyed.
	 * <p>
	 * 注册依赖于指定Bean的其他Bean，销毁时优先销毁依赖Bean。
	 * </p>
	 * @param beanName Bean名称
	 * @param dependentBeanName 依赖Bean名称
	 * @since 2.5
	 */
	void registerDependentBean(String beanName, String dependentBeanName);

	/**
	 * Return the names of all beans which depend on the specified bean, if any.
	 * <p>
	 * 获取所有依赖于指定Bean的Bean名称。
	 * </p>
	 * @param beanName Bean名称
	 * @return 依赖Bean名称数组，无则返回空数组
	 * @since 2.5
	 */
	String[] getDependentBeans(String beanName);

	/**
	 * Return the names of all beans that the specified bean depends on, if any.
	 * <p>
	 * 获取指定Bean所依赖的所有Bean名称。
	 * </p>
	 * @param beanName Bean名称
	 * @return 所依赖Bean名称数组，无则返回空数组
	 * @since 2.5
	 */
	String[] getDependenciesForBean(String beanName);

	/**
	 * Destroy the given bean instance (usually a prototype instance
	 * obtained from this factory) according to its bean definition.
	 * <p>Any exception that arises during destruction should be caught
	 * and logged instead of propagated to the caller of this method.
	 * <p>
	 * 根据Bean定义销毁指定Bean实例（通常为原型实例），异常会被捕获并记录。
	 * </p>
	 * @param beanName Bean定义名称
	 * @param beanInstance 待销毁的Bean实例
	 */
	void destroyBean(String beanName, Object beanInstance);

	/**
	 * Destroy the specified scoped bean in the current target scope, if any.
	 * <p>Any exception that arises during destruction should be caught
	 * and logged instead of propagated to the caller of this method.
	 * <p>
	 * 销毁当前目标Scope中的指定Bean，异常会被捕获并记录。
	 * </p>
	 * @param beanName Scope中的Bean名称
	 */
	void destroyScopedBean(String beanName);

	/**
	 * Destroy all singleton beans in this factory, including inner beans that have
	 * been registered as disposable. To be called on shutdown of a factory.
	 * <p>Any exception that arises during destruction should be caught
	 * and logged instead of propagated to the caller of this method.
	 * <p>
	 * 销毁工厂中所有单例Bean（包括已注册为可销毁的内部Bean），通常在工厂关闭时调用。
	 * </p>
	 */
	void destroySingletons();

}
