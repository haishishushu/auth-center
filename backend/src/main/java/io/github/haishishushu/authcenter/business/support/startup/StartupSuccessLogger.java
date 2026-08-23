package io.github.haishishushu.authcenter.business.support.startup;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ansi.AnsiColor;
import org.springframework.boot.ansi.AnsiOutput;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 服务就绪后输出左右对称、颜色明确的启动信息。
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class StartupSuccessLogger implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(StartupSuccessLogger.class);

    /** IDEA 控制台的中文后备字体约为半角字符宽度的 1.8 倍。 */
    private static final double WIDE_CHARACTER_WIDTH = 1.8;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!(event.getApplicationContext() instanceof WebServerApplicationContext webServerContext)) {
            return;
        }

        int port = webServerContext.getWebServer().getPort();
        String baseUrl = "http://127.0.0.1:" + port;
        log.info("{}", buildBanner(port, baseUrl));
    }

    private static String buildBanner(int port, String baseUrl) {
        String portText = String.valueOf(port);
        List<BannerLine> lines = List.of(
                new BannerLine("✓ 鉴权中台服务启动成功", "✓ 鉴权中台服务启动成功", null),
                new BannerLine("服务端口：" + portText, "服务端口：", portText),
                new BannerLine("访问地址：" + baseUrl, "访问地址：", baseUrl),
                new BannerLine("接口文档：" + baseUrl + "/docs.html", "接口文档：", baseUrl + "/docs.html"),
                new BannerLine("健康检查：" + baseUrl + "/actuator/health/liveness", "健康检查：",
                        baseUrl + "/actuator/health/liveness"));
        int textWidth = (int) Math.ceil(lines.stream()
                .mapToDouble(line -> displayWidth(line.plainText()))
                .max()
                .orElse(0));
        int innerWidth = textWidth + 4;

        return String.join(System.lineSeparator(),
                "",
                green(topBorder(innerWidth)),
                contentLine(lines.getFirst(), textWidth),
                green(middleBorder(innerWidth)),
                contentLine(lines.get(1), textWidth),
                contentLine(lines.get(2), textWidth),
                contentLine(lines.get(3), textWidth),
                contentLine(lines.get(4), textWidth),
                green(bottomBorder(innerWidth)));
    }

    private static String contentLine(BannerLine line, int textWidth) {
        int padding = Math.max(0, (int) Math.round(textWidth - displayWidth(line.plainText())));
        String suffix = " ".repeat(padding) + "  │";
        String value = line.blueValue() == null ? "" : blue(line.blueValue());
        return green("│  " + line.greenText()) + value + green(suffix);
    }

    private static String green(String text) {
        return AnsiOutput.toString(AnsiColor.BRIGHT_GREEN, text, AnsiColor.DEFAULT);
    }

    private static String blue(String text) {
        return AnsiOutput.toString(AnsiColor.BRIGHT_BLUE, text, AnsiColor.DEFAULT);
    }

    private static String topBorder(int innerWidth) {
        return "╭" + "─".repeat(innerWidth) + "╮";
    }

    private static String middleBorder(int innerWidth) {
        return "├" + "─".repeat(innerWidth) + "┤";
    }

    private static String bottomBorder(int innerWidth) {
        return "╰" + "─".repeat(innerWidth) + "╯";
    }

    private static double displayWidth(String text) {
        double width = 0;
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            width += isWideCharacter(codePoint) ? WIDE_CHARACTER_WIDTH : 1;
            index += Character.charCount(codePoint);
        }
        return width;
    }

    private static boolean isWideCharacter(int codePoint) {
        return (codePoint >= 0x2E80 && codePoint <= 0xA4CF)
                || (codePoint >= 0xAC00 && codePoint <= 0xD7A3)
                || (codePoint >= 0xF900 && codePoint <= 0xFAFF)
                || (codePoint >= 0xFE10 && codePoint <= 0xFE19)
                || (codePoint >= 0xFE30 && codePoint <= 0xFE6F)
                || (codePoint >= 0xFF00 && codePoint <= 0xFF60)
                || (codePoint >= 0xFFE0 && codePoint <= 0xFFE6);
    }

    private record BannerLine(String plainText, String greenText, String blueValue) {
    }
}
