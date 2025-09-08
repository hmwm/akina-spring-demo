package com.akina.sub;

import com.akina.BeanPostProcessor;
import com.akina.Component;

@Component
public class MyBeanPostProcessor implements BeanPostProcessor {
    @Override
    public Object beforeInitializationBean(Object bean, String beanName) {
        System.out.println("初始化开始！");
        return bean;
    }

    @Override
    public Object afterInitializationBean(Object bean, String beanName) {
        System.out.println("初始化完成！");
        return bean;
    }
}
