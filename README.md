# Mini-Spring 实现思路详解

## 项目概述

这是一个简化版的Spring框架实现，包含了Spring的核心功能：IoC容器、依赖注入、AOP（通过BeanPostProcessor）、以及SpringMVC的Web层实现。项目使用Java 17开发，通过注解驱动的方式实现组件管理和Web请求处理。

## 整体架构设计

### 1. 核心架构图

```
ApplicationContext (IoC容器)
├── BeanDefinition (Bean定义)
├── BeanPostProcessor (Bean后处理器)
├── DispatcherServlet (Web分发器)
└── TomcatServer (Web服务器)
```

### 2. 技术栈
- **Java 17**: 使用现代Java特性
- **Maven**: 项目管理和依赖管理
- **Tomcat Embed**: 嵌入式Web服务器
- **FastJSON2**: JSON序列化
- **SLF4J + Logback**: 日志框架

## 核心组件实现详解

### 一、IoC容器实现 (ApplicationContext)

#### 1.1 容器初始化流程

```java
public ApplicationContext(String packageName) throws Exception {
    initContext(packageName);
}
```

**初始化步骤：**
1. **包扫描** (`scanPackage`): 扫描指定包下的所有类
2. **Bean定义创建** (`wrapper`): 为每个带有@Component注解的类创建BeanDefinition
3. **BeanPostProcessor初始化**: 优先初始化所有BeanPostProcessor
4. **Bean实例化**: 创建所有Bean实例

#### 1.2 包扫描机制

```java
private List<Class<?>> scanPackage(String packageName) throws Exception {
    // 1. 获取包路径对应的URL资源
    URL resource = this.getClass().getClassLoader().getResource(packageName.replace(".", File.separator));
    
    // 2. 使用Files.walkFileTree递归遍历目录
    Files.walkFileTree(path, new SimpleFileVisitor<>() {
        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            // 3. 处理.class文件，转换为Class对象
            if (absolutePath.toString().endsWith(".class")) {
                String className = replaceStr.substring(packageIndex, replaceStr.length() - ".class".length());
                classList.add(Class.forName(className));
            }
            return FileVisitResult.CONTINUE;
        }
    });
}
```

**关键点：**
- 使用反射机制动态加载类
- 支持递归扫描子包
- 自动过滤非.class文件

#### 1.3 Bean定义 (BeanDefinition)

```java
public class BeanDefinition {
    private final String name;           // Bean名称
    private final Constructor<?> constructor;  // 构造函数
    private final Method postConstructMethod;  // @PostConstruct方法
    private final List<Field> autowiredFields; // @Autowired字段
    private final Class<?> beanType;     // Bean类型
}
```

**Bean定义创建过程：**
1. 从@Component注解获取Bean名称（默认为类名）
2. 获取无参构造函数
3. 查找@PostConstruct注解的方法
4. 收集所有@Autowired注解的字段

#### 1.4 Bean实例化流程

```java
private Object doCreateBean(BeanDefinition beanDefinition) {
    // 1. 创建Bean实例
    Constructor<?> constructor = beanDefinition.getConstructor();
    Object bean = constructor.newInstance();
    
    // 2. 防止循环依赖 - 提前放入loadingIoc
    loadingIoc.put(beanDefinition.getName(), bean);
    
    // 3. 依赖注入
    autowiredBean(bean, beanDefinition);
    
    // 4. Bean初始化（后处理器 + @PostConstruct）
    bean = initializeBean(bean, beanDefinition);
    
    // 5. 完成创建，移入正式容器
    loadingIoc.remove(beanDefinition.getName());
    ioc.put(beanDefinition.getName(), bean);
    
    return bean;
}
```

**循环依赖解决机制：**
- 使用`loadingIoc`临时存储正在创建的Bean
- 在依赖注入阶段，如果Bean正在创建中，直接返回半成品
- 避免无限递归调用

### 二、依赖注入实现

#### 2.1 字段注入

```java
private void autowiredBean(Object bean, BeanDefinition beanDefinition) throws IllegalAccessException {
    for (Field autowriedField : beanDefinition.getAutowiredFields()) {
        autowriedField.setAccessible(true);
        // 根据字段类型获取对应的Bean
        autowriedField.set(bean, getBean(autowriedField.getType()));
    }
}
```

**注入策略：**
- 支持按类型注入（`getBean(Class<T> beanType)`）
- 支持按名称注入（通过@Component的name属性）
- 使用反射设置字段值

#### 2.2 Bean查找机制

```java
public <T> T getBean(Class<T> beanType) {
    // 1. 遍历所有BeanDefinition，找到匹配的类型
    String beanName = this.beanDefinitionMap.values().stream()
        .filter(bd -> beanType.isAssignableFrom(bd.getBeanType()))
        .map(BeanDefinition::getName)
        .findFirst()
        .orElse(null);
    
    // 2. 根据名称获取Bean实例
    return (T) getBean(beanName);
}
```

### 三、BeanPostProcessor机制

#### 3.1 后处理器接口

```java
public interface BeanPostProcessor {
    default Object beforeInitializeBean(Object bean, String beanName) {
        return bean;
    }
    
    default Object afterInitializeBean(Object bean, String beanName) {
        return bean;
    }
}
```

#### 3.2 后处理器初始化

```java
private void initBeanPostProcessor() {
    beanDefinitionMap.values().stream()
        .filter(bd -> BeanPostProcessor.class.isAssignableFrom(bd.getBeanType()))
        .map(this::createBean)
        .map(BeanPostProcessor.class::cast)
        .forEach(postProcessors::add);
}
```

**关键点：**
- BeanPostProcessor优先于其他Bean初始化
- 支持多个后处理器链式调用
- 在Bean初始化的前后提供扩展点

#### 3.3 Bean初始化流程

```java
private Object initializeBean(Object bean, BeanDefinition beanDefinition) throws Exception {
    // 1. 前置处理
    for (BeanPostProcessor postProcessor : postProcessors) {
        bean = postProcessor.beforeInitializeBean(bean, beanDefinition.getName());
    }
    
    // 2. 执行@PostConstruct方法
    Method postConstructMethod = beanDefinition.getPostConstructMethod();
    if (postConstructMethod != null) {
        postConstructMethod.invoke(bean);
    }
    
    // 3. 后置处理
    for (BeanPostProcessor postProcessor : postProcessors) {
        bean = postProcessor.afterInitializeBean(bean, beanDefinition.getName());
    }
    
    return bean;
}
```

### 四、SpringMVC实现

#### 4.1 DispatcherServlet核心功能

```java
@Component
public class DispatcherServlet extends HttpServlet implements BeanPostProcessor {
    private Map<String, WebHandler> handlerMap = new HashMap<>();
    
    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) {
        // 1. 查找处理器
        WebHandler handler = findHandler(req);
        
        // 2. 解析方法参数
        Object[] args = resolveArgs(req, handler.getMethod());
        
        // 3. 调用控制器方法
        Object result = handler.getMethod().invoke(controllerBean, args);
        
        // 4. 处理返回结果
        switch (handler.getResultType()) {
            case HTML -> // 直接输出HTML
            case JSON -> // JSON序列化输出
            case LOCAL -> // 模板渲染
        }
    }
}
```

#### 4.2 请求映射机制

```java
@Override
public Object afterInitializeBean(Object bean, String beanName) {
    if (!bean.getClass().isAnnotationPresent(Controller.class)) {
        return bean;
    }
    
    // 1. 获取类级别的@RequestMapping
    RequestMapping classRm = bean.getClass().getAnnotation(RequestMapping.class);
    String classUrl = classRm != null ? classRm.value() : "";
    
    // 2. 遍历所有方法，注册映射
    Arrays.stream(bean.getClass().getDeclaredMethods())
        .filter(m -> m.isAnnotationPresent(RequestMapping.class))
        .forEach(m -> {
            RequestMapping methodRm = m.getAnnotation(RequestMapping.class);
            String key = classUrl.concat(methodRm.value());
            WebHandler webHandler = new WebHandler(bean, m);
            handlerMap.put(key, webHandler);
        });
    
    return bean;
}
```

**URL映射规则：**
- 类级别@RequestMapping + 方法级别@RequestMapping
- 支持路径拼接
- 防止重复映射

#### 4.3 参数解析机制

```java
private Object[] resolveArgs(HttpServletRequest req, Method method) {
    Parameter[] parameters = method.getParameters();
    Object[] args = new Object[parameters.length];
    
    for (int i = 0; i < parameters.length; i++) {
        Parameter parameter = parameters[i];
        String value = null;
        
        // 1. 优先使用@Param注解指定的参数名
        Param param = parameter.getAnnotation(Param.class);
        if (param != null) {
            value = req.getParameter(param.value());
        } else {
            // 2. 使用参数名作为请求参数名
            value = req.getParameter(parameter.getName());
        }
        
        // 3. 类型转换
        Class<?> parameterType = parameter.getType();
        if (String.class.isAssignableFrom(parameterType)) {
            args[i] = value;
        } else if (Integer.class.isAssignableFrom(parameterType)) {
            args[i] = Integer.parseInt(value);
        }
    }
    
    return args;
}
```

#### 4.4 返回结果处理

**三种返回类型：**

1. **HTML类型**：直接输出字符串
```java
case HTML -> {
    resp.setContentType("text/html;charset=UTF-8");
    resp.getWriter().write(result.toString());
}
```

2. **JSON类型**：使用@ResponseBody注解标记
```java
case JSON -> {
    resp.setContentType("application/json;charset=UTF-8");
    resp.getWriter().write(JSONObject.toJSONString(result));
}
```

3. **模板类型**：返回ModelAndView对象
```java
case LOCAL -> {
    ModelAndView mv = (ModelAndView) result;
    String view = mv.getView();
    InputStream resourceAsStream = this.getClass().getClassLoader().getResourceAsStream(view);
    String html = new String(resourceAsStream.readAllBytes());
    html = renderTemplate(html, mv.getContext());
    resp.setContentType("text/html;charset=UTF-8");
    resp.getWriter().write(html);
}
```

#### 4.5 模板渲染机制

```java
private String renderTemplate(String template, Map<String, String> context) {
    // 使用正则表达式替换模板变量
    Pattern PATTERN = Pattern.compile("shengsheng\\{(.*?)}");
    Matcher matcher = PATTERN.matcher(template);
    StringBuilder sb = new StringBuilder();
    
    while (matcher.find()) {
        String key = matcher.group(1);
        String value = context.getOrDefault(key, "");
        matcher.appendReplacement(sb, Matcher.quoteReplacement(value));
    }
    matcher.appendTail(sb);
    
    return sb.toString();
}
```

**模板语法：** `shengsheng{variableName}`

### 五、Web服务器集成

#### 5.1 TomcatServer实现

```java
@Component
public class TomcatServer {
    @Autowired
    private DispatcherServlet dispatcherServlet;
    
    @PostConstruct
    public void start() throws LifecycleException {
        // 1. 配置日志
        LogManager.getLogManager().reset();
        SLF4JBridgeHandler.install();
        
        // 2. 创建Tomcat实例
        Tomcat tomcat = new Tomcat();
        tomcat.setPort(8080);
        tomcat.getConnector();
        
        // 3. 添加Servlet映射
        String contextPath = "";
        Context context = tomcat.addContext(contextPath, docBase);
        tomcat.addServlet(contextPath, "dispatcherServlet", dispatcherServlet);
        context.addServletMappingDecoded("/*", "dispatcherServlet");
        
        // 4. 启动服务器
        tomcat.start();
    }
}
```

## 注解系统设计

### 1. 核心注解

| 注解 | 作用 | 使用位置 |
|------|------|----------|
| @Component | 标记为Spring管理的Bean | 类 |
| @Autowired | 依赖注入 | 字段 |
| @PostConstruct | Bean初始化后执行 | 方法 |
| @Controller | 标记为控制器 | 类 |
| @RequestMapping | 请求映射 | 类、方法 |
| @ResponseBody | 返回JSON数据 | 方法 |
| @Param | 参数绑定 | 方法参数 |

### 2. 注解处理流程

1. **编译时**：注解信息保留在字节码中
2. **运行时**：通过反射获取注解信息
3. **处理时**：根据注解信息执行相应逻辑

## 项目启动流程

### 1. 启动入口

```java
public class Main {
    public static void main(String[] args) throws Exception {
        new ApplicationContext("tech.insight.spring");
    }
}
```

### 2. 完整启动流程

```
1. 创建ApplicationContext实例
   ↓
2. 扫描包 "tech.insight.spring"
   ↓
3. 创建BeanDefinition
   ↓
4. 初始化BeanPostProcessor
   ↓
5. 创建所有Bean实例
   ↓
6. DispatcherServlet注册URL映射
   ↓
7. TomcatServer启动Web服务器
   ↓
8. 应用就绪，等待请求
```

## 设计模式应用

### 1. 单例模式
- ApplicationContext作为IoC容器，管理所有Bean实例
- 每个Bean在容器中只有一个实例

### 2. 工厂模式
- BeanDefinition作为Bean的工厂定义
- ApplicationContext作为Bean工厂

### 3. 模板方法模式
- BeanPostProcessor提供Bean初始化的扩展点
- 子类可以重写before/after方法

### 4. 策略模式
- WebHandler根据返回类型选择不同的处理策略
- HTML、JSON、模板三种不同的响应策略

### 5. 责任链模式
- 多个BeanPostProcessor形成处理链
- 请求在DispatcherServlet中按链处理

## 核心特性总结

### 1. IoC容器特性
- ✅ 包扫描和组件注册
- ✅ 依赖注入（字段注入）
- ✅ 循环依赖解决
- ✅ Bean生命周期管理
- ✅ 后处理器扩展机制

### 2. SpringMVC特性
- ✅ 请求映射和分发
- ✅ 参数自动绑定
- ✅ 多种返回类型支持
- ✅ 模板渲染
- ✅ JSON序列化

### 3. 扩展性设计
- ✅ 注解驱动的配置
- ✅ 插件化的后处理器
- ✅ 可扩展的返回类型处理
- ✅ 灵活的模板系统

## 学习价值

这个Mini-Spring项目虽然功能简化，但涵盖了Spring框架的核心思想：

1. **IoC容器**：理解依赖注入和控制反转的本质
2. **AOP机制**：通过BeanPostProcessor理解切面编程
3. **MVC架构**：理解Web层的请求处理流程
4. **注解驱动**：理解现代Spring的配置方式
5. **设计模式**：学习框架设计中的常用模式

通过这个项目，可以深入理解Spring框架的内部工作原理，为学习更复杂的框架打下坚实基础。

## 项目结构

```
mini_spring/
├── src/main/java/tech/insight/spring/
│   ├── ApplicationContext.java      # IoC容器核心
│   ├── BeanDefinition.java          # Bean定义
│   ├── BeanPostProcessor.java       # 后处理器接口
│   ├── Main.java                    # 启动类
│   ├── Component.java               # 组件注解
│   ├── Autowired.java               # 依赖注入注解
│   ├── PostConstruct.java           # 初始化注解
│   └── sub/                         # 示例Bean
│       ├── Cat.java
│       └── Dog.java
├── src/main/java/tech/insight/spring/web/
│   ├── DispatcherServlet.java       # Web分发器
│   ├── TomcatServer.java            # Web服务器
│   ├── Controller.java              # 控制器注解
│   ├── RequestMapping.java          # 请求映射注解
│   ├── ResponseBody.java            # 响应体注解
│   ├── Param.java                   # 参数注解
│   ├── WebHandler.java              # Web处理器
│   ├── ModelAndView.java            # 模型视图
│   ├── HelloController.java         # 示例控制器
│   └── User.java                    # 用户实体
├── src/main/resources/
│   └── index.html                   # 模板文件
└── pom.xml                          # Maven配置
```

这个项目是学习Spring框架内部机制的绝佳示例，通过简化的实现帮助理解复杂框架的设计思想。