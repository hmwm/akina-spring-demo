package com.akina.web;

import com.akina.AkinaPostConstruct;
import com.akina.Component;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import org.slf4j.bridge.SLF4JBridgeHandler;

import java.io.File;
import java.io.IOException;
import java.util.logging.LogManager;

// 注册为spring组件，启动spring即可启动
@Component
public class TomcatServer {

    @AkinaPostConstruct // 初始化后自动启动
    public void start() throws LifecycleException {
        // 日志转换代码
        LogManager.getLogManager().reset();
        SLF4JBridgeHandler.removeHandlersForRootLogger();
        SLF4JBridgeHandler.install();

        int port = 8080;
        Tomcat tomcat = new Tomcat();
        tomcat.setPort(port);
        tomcat.getConnector();

        String contextPath = "";
        String docBase = new File(".").getAbsolutePath();
        Context context = tomcat.addContext(contextPath, docBase);

        tomcat.addServlet(contextPath, "helloServlet", new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
                resp.setContentType("text/html");
                resp.getWriter().write("<h1>Hello akina World</h1> <br>" + req.getRequestURI());
            }
        });

        context.addServletMappingDecoded("/*", "helloServlet");
        tomcat.start();
        System.out.println("Server started : " + port);
    }
}
