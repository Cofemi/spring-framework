/*
 * Copyright 2002-2015 the original author or authors.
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

package org.springframework.core;

/**
 * Common interface for managing aliases. Serves as super-interface for
 * {@link org.springframework.beans.factory.support.BeanDefinitionRegistry}.
 *
 * <hr/>
 * <p>中文翻译：别名管理的通用接口。作为
 * {@link org.springframework.beans.factory.support.BeanDefinitionRegistry}
 * 的超接口，用于统一处理组件名称与其别名之间的映射关系。</p>
 *
 * <hr/>
 * 接口作用总结：
 * <ul>
 *   <li>提供注册、移除、查询别名的统一方法。</li>
 *   <li>实现类应保证并发安全并避免循环别名。</li>
 * </ul>
 * <hr/>
 *
 * @author Juergen Hoeller
 * @since 2.5.2
 */
public interface AliasRegistry {

	/**
	 * Given a name, register an alias for it.
	 * <p>为指定的规范名称注册一个别名。实现应校验参数有效性、避免循环别名，
	 * 并在不允许覆盖时抛出 IllegalStateException。
	 *
	 * @param name the canonical name
	 * @param alias the alias to be registered
	 * @throws IllegalStateException if the alias is already in use
	 * and may not be overridden
	 *
	 */
	void registerAlias(String name, String alias);

	/**
	 * Remove the specified alias from this registry.
	 * <p>从注册表中移除指定别名，若别名不存在应抛出 IllegalStateException。
	 *
	 * @param alias the alias to remove
	 * @throws IllegalStateException if no such alias was found
	 */
	void removeAlias(String alias);

	/**
	 * Determine whether this given name is defines as an alias
	 * (as opposed to the name of an actually registered component).
	 * <p>判断给定名称是否已被定义为别名（而非规范名）。返回 true 表示是别名。
	 *
	 * @param name the name to check
	 * @return whether the given name is an alias
	 */
	boolean isAlias(String name);

	/**
	 * Return the aliases for the given name, if defined.
	 * <p>获取指定规范名对应的所有别名（若无则返回空数组），实现应处理传递别名并保证线程安全。
	 *
	 * @param name the name to check for aliases
	 * @return the aliases, or an empty array if none
	 */
	String[] getAliases(String name);

}
