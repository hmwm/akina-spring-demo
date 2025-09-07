package com.akina;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @author Akina
 * //@Target(TYPE) → 限定注解能放在类/接口上。
 * //@Retention(RUNTIME) → 限定注解在运行时还能被反射读取。
 * 这两行是让你的 @Component 具备 框架级注解的基本属性，不然 Spring（或你的 mini-spring）没法在运行时扫描并识别它。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface Component {
    String name() default "";
}
