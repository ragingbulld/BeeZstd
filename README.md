# BeeZstd 单服务器模组

这是 BeeZstd 的单服务器联机模组源码分支，用于维护原始 Fabric 模组实现。

## 分支用途

该分支保留单服务器联机所需的模组源码，包括：

- 服务端与客户端入口
- 登录协商与压缩切换逻辑
- `/beezstd` 命令
- 流式 Zstd 编解码与测试代码

不包含 Velocity 插件源码。若要维护 Velocity 配套版本，请切换到带 `velocity` 前缀的源码分支。

## 环境要求

- Java 21
- Gradle Wrapper（仓库已自带）
- Fabric Loader >= 0.19.1
- Minecraft 1.21.1

## 构建方法

```bash
./gradlew build
```

构建产物位于：

```text
build/libs/
```

## 许可证

[MIT](./LICENSE)
