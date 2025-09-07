package com.akina.sub;

import com.akina.AkinaPostConstruct;
import com.akina.Component;


@Component
public class Cat {

    @Autowired
    private Dog dog;

    @AkinaPostConstruct
    public void init() {
        System.out.println("Cat创建了，有一个属性：" + dog);
    }
}
