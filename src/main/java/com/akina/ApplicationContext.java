package com.akina;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Akina
 */
public class ApplicationContext {

    private List<Class<?>> componentClassList;

    public ApplicationContext(String packageName) throws Exception {
        initContext(packageName);
    }

    // 检查重复名使用的map
    // 就是你的全局注册表，每个 beanName 对应一个 BeanDefinition。
    private final Map<String, BeanDefinition> beanDefinitionMap = new HashMap<>();

    // IOC容器
    private final Map<String, Object> ioc = new HashMap<>();

    // loadingIoc 二级缓存，实际上就是存放一个
    // 半成品（没有初始化完成的对象），等加载完成后，再替换为实际的对象
    private final Map<String, Object> loadingIoc = new HashMap<>();

    private final List<BeanPostProcessor> beanPostProcessors = new ArrayList<>();

    /*
        拿对象
        按名字拿
        按类型拿
        拿所有满足类型需求的bean
        为什么不用类型作为 key？
        因为一个接口/父类可能有多个实现，无法唯一确定。
           为什么用名字？
        名字是唯一标识，可以解决多实现冲突问题。
            按类型取：只能靠遍历 + 筛选。
            按名字取：直接命中，效率高。
         */
    public Object getBean(String beanName) {
        if (beanName == null) return null;

        Object bean = this.ioc.get(beanName);
        if (bean != null) return bean;

        if (beanDefinitionMap.containsKey(beanName)) {
            bean = creatBean(beanDefinitionMap.get(beanName));
            return bean;
        }
        return null;
    }

    public <T> T getBean(Class<T> beanType) {
        String beanName = this.beanDefinitionMap.values().stream()
                .filter(bd -> beanType.isAssignableFrom(bd.getBeanType()))
                .map(BeanDefinition::getBeanName)
                .findFirst().orElse(null);

        return (T) getBean(beanName);

//        return this.ioc.values().stream()
//                .filter(bean -> beanType.isAssignableFrom(bean.getClass())) // 这个判断等价于：“bean 的类型是否可以赋值给 beanType”。
//                // beanType.isAssignableFrom(...)：判断类型是否兼容。
//                .map(bean -> (T)bean)
//                .findAny()
//                .orElse(null);
    }

    public <T> List<T> getBeans(Class<T> beanType) {
        return this.beanDefinitionMap.values().stream()
                .filter(bd -> beanType.isAssignableFrom(bd.getBeanType()))
                .map(BeanDefinition::getBeanName)
                .map(this::getBean)
                .map((bean) -> (T) bean)
                .toList();

//        return this.ioc.values().stream()
//                .filter(bean -> beanType.isAssignableFrom(bean.getClass()))
//                .map(bean -> (T)bean)
//                .toList();
    }

    /*
    造对象
    上下文初始化阶段就需要造出对象

    **Spring中的怎么造对象是从框架角度考虑的，不是调用构造函数，
    而是考虑构造函数上如果有参数，参数怎么来。如果有属性，属性是怎么自动注入的。
    如果对象定义了生命周期函数，这些生命周期由谁来执行，这些才是怎么造的考虑范围**
     */

    // 这个函数中所有造的对象都应该初始化完成
    public void initContext(String packageName) throws Exception {
        // c.isAnnotationPresent(Component.class) 用反射判断
        scanPackage(packageName).stream()
                .filter(this::canCreate)// 筛选
                .forEach(this::wrapper); // 映射

        initBeanPostProcessor();

        beanDefinitionMap.values().forEach(this::creatBean);  // 消费
//        List<Class<?>> componentClassList =
//                scanPackage(packageName).stream().filter(c -> c.isAnnotationPresent(Component.class)).toList();
    }

    private void initBeanPostProcessor() {
        beanDefinitionMap.values().stream()
                .filter(bd -> BeanPostProcessor.class.isAssignableFrom(bd.getBeanType()))
                .map(this::creatBean)
                .map((bean) -> (BeanPostProcessor) bean)
                .forEach(beanPostProcessors::add);
    }

    protected boolean canCreate(Class<?> clazz) {
        return clazz.isAnnotationPresent(Component.class);
    }

    protected Object creatBean(BeanDefinition beanDefinition) {
        String beanName = beanDefinition.getBeanName();
        if (ioc.containsKey(beanName)) {
            return ioc.get(beanName);
        }
        if (loadingIoc.containsKey(beanName)) {
            return loadingIoc.get(beanName);
        }
        return doCreateBean(beanDefinition);
    }

    private Object doCreateBean(BeanDefinition beanDefinition) {
        Constructor<?> constructor = beanDefinition.getConstructor();
        Object bean = null;
        /*
        Bean 的生命周期流程是：实例化 → 依赖注入 → 初始化(@PostConstruct) → 使用
         */
        try {
            bean = constructor.newInstance();                       // 实例化
            loadingIoc.put(beanDefinition.getBeanName(), bean);
            autowiredBean(bean, beanDefinition);                    // 依赖注入
            bean = initializeBean(bean, beanDefinition);            // 初始化

            // BeanPostProcessor处理后重新赋值（最后拿到的）bean和初始化的bean可能不是一个bean了
            loadingIoc.remove(beanDefinition.getBeanName());
            ioc.put(beanDefinition.getBeanName(), bean);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return bean;
    }

    private Object initializeBean(Object bean, BeanDefinition beanDefinition) throws InvocationTargetException, IllegalAccessException {
        //前操作
        for (BeanPostProcessor beanPostProcessor : beanPostProcessors) {
            bean = beanPostProcessor.beforeInitializationBean(bean, beanDefinition.getBeanName());
        }

        // 初始化
        Method postConstructMethod = beanDefinition.getPostConstructMethod();
        if (postConstructMethod != null) {
            postConstructMethod.invoke(bean);
        }

        // 后操作
        for (BeanPostProcessor beanPostProcessor : beanPostProcessors) {
            bean = beanPostProcessor.afterInitializationBean(bean, beanDefinition.getBeanName());
        }

        return bean;
    }

    private void autowiredBean(Object bean, BeanDefinition beanDefinition) throws IllegalAccessException {
        for (Field autowiredField : beanDefinition.getAutowiredFields()) {
            autowiredField.setAccessible(true);
            // 这里默认规定固定按类型get，丢给ioc处理获得bean
            autowiredField.set(bean, getBean(autowiredField.getType()));
        }
    }

    protected BeanDefinition wrapper(Class<?> beanClass) {
        BeanDefinition beanDefinition = new BeanDefinition(beanClass);
        if (beanDefinitionMap.containsKey(beanDefinition.getBeanName())) {
            throw new RuntimeException("Duplicate bean name: " + beanDefinition.getBeanName());
        }
        beanDefinitionMap.put(beanDefinition.getBeanName(), beanDefinition);
        return beanDefinition;
    }
    //
    private List<Class<?>> scanPackage(String packageName) throws Exception {
        List<Class<?>> classList = new ArrayList<>();
        // 1. 获取包路径对应的URL资源.
        // 找到包对应的目录路径”，至于类文件还是要靠你后续的 Files.walkFileTree 来递归扫描。
        // 传入com.akina 得到target/classes/com/akina
        URL resource = this.getClass()
                .getClassLoader()
                .getResource(packageName.replace(".", File.separator));

        Path path = Path.of(resource.toURI());
        // 2. 使用Files.walkFileTree递归遍历目录
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                // 3. 处理.class文件，转换为Class对象
                Path absolutePath = file.toAbsolutePath();
                if (absolutePath.toString().endsWith(".class")) {
                    String replaceStr = absolutePath.toString().replace(File.separator, ".");
                    int packageIndex = replaceStr.indexOf(packageName);
                    String className = replaceStr.substring(packageIndex, replaceStr.length() - ".class".length());
                    try {
                        classList.add(Class.forName(className));
                    } catch (ClassNotFoundException e) {
                        throw new RuntimeException(e);
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return classList;
    }
}
