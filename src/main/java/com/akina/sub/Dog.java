package com.akina.sub;

import com.akina.AkinaPostConstruct;
import com.akina.Component;

@Component
public class Dog {

    @Autowired
    private Cat cat;


    @AkinaPostConstruct
    public void init() {
        System.out.println("Dog创建了，有一个属性：" + cat);

    }
}
