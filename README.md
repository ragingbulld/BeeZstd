# BeeZstdVelocity Plugin

这是 BeeZstdVelocity 的源码分支，用于维护 Velocity 插件本体。

## 分支用途

该分支只保留 Velocity 插件相关源码，包括：

- 登录阶段协商逻辑
- `/beezstd` 代理命令
- Velocity 侧流式 Zstd 编解码接管逻辑
- 插件配置、测试代码与 Gradle 构建文件

不包含 Fabric 客户端模组源码。

## 环境要求

- Java 21
- Gradle Wrapper（仓库已自带）
- Velocity 3.4.x

## 构建方法

```bash
./gradlew build
```

构建产物位于：

```text
build/libs/
```

## 说明

如果你要维护 Velocity 配套的客户端模组源码，请切换到 `feat/velocity-client-mod-source` 分支。
