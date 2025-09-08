package com.akina.sub;

import com.akina.BeanPostProcessor;
import com.akina.Component;

@Component
public class MyLogBeanPostProcessor implements BeanPostProcessor {
    @Override
    public Object beforeInitializationBean(Object bean, String beanName) {
        System.out.println("----------");
        return bean;
    }

}
