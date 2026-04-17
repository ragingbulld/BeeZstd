# BeeZstd Client Mod

这是 BeeZstd 的 Velocity 配套客户端模组源码分支，用于维护 Fabric 客户端模组本体。

## 分支用途

该分支只保留与 Velocity 插件配套使用的客户端模组源码，包括：

- 客户端登录协商逻辑
- `/beezstd` 客户端命令
- 流式 Zstd 编解码接管逻辑
- Fabric 构建配置与测试代码

不包含单服务器联机支持代码，也不包含 Velocity 插件源码。

## 环境要求

- Java 21
- Gradle Wrapper（仓库已自带）
- Fabric Loader >= 0.16.10
- Minecraft 1.21.1

## 构建方法

```bash
./gradlew build
```

构建产物位于：

```text
build/libs/
```

## 说明

如果你要维护 Velocity 插件源码，请切换到 `feat/velocity-plugin-source` 分支。
