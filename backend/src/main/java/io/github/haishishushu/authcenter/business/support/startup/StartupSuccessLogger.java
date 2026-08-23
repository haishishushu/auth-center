package io.github.haishishushu.authcenter.business.support.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * 服务启动成功后的控制台展示信息。
 * 统一走日志框架输出，避免使用 System.out 破坏日志格式。
 */
@Component
public class StartupSuccessLogger implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(StartupSuccessLogger.class);

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!(event.getApplicationContext() instanceof WebServerApplicationContext webServerContext)) {
            return;
        }
        int port = webServerContext.getWebServer().getPort();
        String baseUrl = "http://127.0.0.1:" + port;
        log.info(System.lineSeparator() + buildBanner(port, baseUrl));
        log.info("服务启动完成 | 服务=鉴权中台服务 端口={} 访问地址={}", port, baseUrl);
    }

    private static String buildBanner(int port, String baseUrl) {
        return String.join(System.lineSeparator(),
                topBorder(),
                centerLine("鉴权中台服务启动成功"),
                middleBorder(),
                contentLine("服务端口：" + port),
                contentLine("访问地址：" + baseUrl),
                contentLine("接口文档：" + baseUrl + "/docs.html"),
                contentLine("健康检查：" + baseUrl + "/actuator/health/liveness"),
                bottomBorder());
    }

    private static String topBorder() {
        return "┌" + "─".repeat(BannerStyle.INNER_WIDTH) + "┐";
    }

    private static String middleBorder() {
        return "├" + "─".repeat(BannerStyle.INNER_WIDTH) + "┤";
    }

    private static String bottomBorder() {
        return "└" + "─".repeat(BannerStyle.INNER_WIDTH) + "┘";
    }

    private static String centerLine(String text) {
        int padding = Math.max(0, BannerStyle.TEXT_WIDTH - displayWidth(text));
        int left = padding / 2;
        int right = padding - left;
        return contentLine(" ".repeat(left) + text + " ".repeat(right));
    }

    private static String contentLine(String text) {
        int padding = Math.max(0, BannerStyle.TEXT_WIDTH - displayWidth(text));
        return "│  " + text + " ".repeat(padding) + "  │";
    }

    private static int displayWidth(String text) {
        int width = 0;
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            width += isWideCharacter(codePoint) ? 2 : 1;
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

    private static final class BannerStyle {

        private static final int TEXT_WIDTH = 68;

        private static final int INNER_WIDTH = TEXT_WIDTH + 4;

        private BannerStyle() {
        }
    }
}
