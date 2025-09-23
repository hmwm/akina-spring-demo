package com.akina.web;

@Controller
@RequestMapping("/hello")
public class HelloController {

    @RequestMapping("/a")
    public String hello() {
        return "hello";
    }
}
