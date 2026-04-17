package cn.ragingbull.beezstd.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;

public final class BeeZstdVelocityCommand implements SimpleCommand {

    public static final String PERMISSION = "beezstd.admin";

    private final Logger logger;

    public BeeZstdVelocityCommand(Logger logger) {
        this.logger = logger;
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission(PERMISSION);
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] arguments = invocation.arguments();
        if (arguments.length == 0 || "status".equalsIgnoreCase(arguments[0])) {
            source.sendMessage(Component.text("BeeZstd 状态", NamedTextColor.GOLD));
            source.sendMessage(labeledLine("当前压缩等级：", Integer.toString(BeeZstdVelocityConfig.getCompressionLevel()), NamedTextColor.AQUA));
            source.sendMessage(labeledLine("当前 FLUSH 间隔：", BeeZstdVelocityConfig.getFlushIntervalMillis() + " ms", NamedTextColor.AQUA));
            return;
        }
        if (arguments.length == 2 && "setlevel".equalsIgnoreCase(arguments[0])) {
            handleSetLevel(source, arguments[1]);
            return;
        }
        if (arguments.length == 2 && "setflush".equalsIgnoreCase(arguments[0])) {
            handleSetFlush(source, arguments[1]);
            return;
        }
        source.sendMessage(Component.text("用法：/beezstd [status|setlevel <1-22>|setflush <毫秒>]", NamedTextColor.RED));
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        if (!hasPermission(invocation)) {
            return List.of();
        }
        String[] arguments = invocation.arguments();
        if (arguments.length == 0) {
            return List.of("status");
        }
        if (arguments.length == 1) {
            return suggestFirstArgument(arguments[0]);
        }
        if (arguments.length == 2 && ("setlevel".equalsIgnoreCase(arguments[0]) || "setflush".equalsIgnoreCase(arguments[0]))) {
            return List.of();
        }
        return List.of();
    }

    private static List<String> suggestFirstArgument(String prefix) {
        return suggestByPrefix(prefix, List.of("status"));
    }

    private static List<String> suggestByPrefix(String prefix, List<String> candidates) {
        String normalizedPrefix = prefix.toLowerCase();
        return candidates.stream()
                .filter(candidate -> candidate.startsWith(normalizedPrefix))
                .toList();
    }

    private static Component labeledLine(String label, String value, NamedTextColor valueColor) {
        return Component.text(label, NamedTextColor.YELLOW)
                .append(Component.text(value, valueColor));
    }

    private void handleSetLevel(CommandSource source, String argument) {
        try {
            int level = Integer.parseInt(argument);
            if (!BeeZstdVelocityConfig.setCompressionLevel(level, logger)) {
                source.sendMessage(Component.text("BeeZstd 设置失败：压缩等级必须在 1 到 22 之间。", NamedTextColor.RED));
                return;
            }
            source.sendMessage(Component.text("BeeZstd 设置成功", NamedTextColor.GOLD));
            source.sendMessage(labeledLine("代理压缩等级已更新为：", Integer.toString(level), NamedTextColor.AQUA));
            source.sendMessage(labeledLine("说明：", "新连接会使用代理端最新配置。", NamedTextColor.GRAY));
        } catch (NumberFormatException exception) {
            source.sendMessage(Component.text("BeeZstd 设置失败：压缩等级必须是整数。", NamedTextColor.RED));
        }
    }

    private void handleSetFlush(CommandSource source, String argument) {
        try {
            int flushIntervalMillis = Integer.parseInt(argument);
            if (!BeeZstdVelocityConfig.setFlushIntervalMillis(flushIntervalMillis, logger)) {
                source.sendMessage(Component.text("BeeZstd 设置失败：FLUSH 间隔必须大于或等于 0 ms。", NamedTextColor.RED));
                return;
            }
            source.sendMessage(Component.text("BeeZstd 设置成功", NamedTextColor.GOLD));
            source.sendMessage(labeledLine("代理 FLUSH 间隔已更新为：", flushIntervalMillis + " ms", NamedTextColor.AQUA));
            source.sendMessage(labeledLine("说明：", "新连接会使用代理端最新配置。", NamedTextColor.GRAY));
        } catch (NumberFormatException exception) {
            source.sendMessage(Component.text("BeeZstd 设置失败：FLUSH 间隔必须是整数。", NamedTextColor.RED));
        }
    }
}
