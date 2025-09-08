package com.akina;

import com.akina.sub.Autowired;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * @author Akina
 * 真正造对象时，确实需要用到 大量反射（调用构造函数、设置字段值、执行 @PostConstruct 方法等）。
 * BeanDefinition 就是 Bean 的元信息（描述信息），不是对象本身。
 * 它的作用就是：在真正创建对象之前，先把“怎么创建它、它叫什么、构造器是什么”等关键信息记录下来。
 * 建议的封装思路

 */
public class BeanDefinition {

    private final String beanName;

    private final Constructor<?> constructor;

    private final Method postConstructMethod;

    private final List<Field> autowiredFields;

    private final Class<?> beanType;
    /*
    定义阶段
     */
    public BeanDefinition(Class<?> beanClass) {
        this.beanType = beanClass;
        Component component = beanClass.getDeclaredAnnotation(Component.class);
        this.beanName = component.name().isEmpty() ? beanClass.getSimpleName() : component.name();
        try {
            this.constructor = beanClass.getConstructor();
            this.postConstructMethod = Arrays.stream(beanClass.getDeclaredMethods())
                    .filter(m -> m.isAnnotationPresent(AkinaPostConstruct.class))
                    .findFirst()
                    .orElse(null);
            this.autowiredFields = Arrays.stream(beanClass.getDeclaredFields())
                    .filter(f -> f.isAnnotationPresent(Autowired.class))
                    .toList();
        } catch (NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
    }

    public String getBeanName() {
        return beanName;
    }

    public Constructor<?> getConstructor() {
        return constructor;
    }

    public Method getPostConstructMethod() {
        return postConstructMethod;
    }

    public List<Field> getAutowiredFields() {
        return autowiredFields;
    }

    public Class<?> getBeanType() {
        return beanType;
    }
}
