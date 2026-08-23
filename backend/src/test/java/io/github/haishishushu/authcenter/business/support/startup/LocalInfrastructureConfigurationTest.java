package io.github.haishishushu.authcenter.business.support.startup;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * 锁定本地开发环境的基础设施端口，防止应用配置与 Docker Compose 映射发生漂移。
 */
class LocalInfrastructureConfigurationTest {

    @Test
    void shouldUseExpectedLocalMySqlAndRedisPorts() throws IOException {
        String applicationConfig = Files.readString(
                Path.of("src/main/resources/application.yml"), StandardCharsets.UTF_8);
        String composeConfig = Files.readString(
                Path.of("../docker-compose.yml"), StandardCharsets.UTF_8);

        assertThat(applicationConfig)
                .contains("jdbc:mysql://127.0.0.1:3307/auth_center")
                .containsPattern("(?s)redis:.*?host: 127\\.0\\.0\\.1\\R\\s+port: 6379")
                .contains("password: \"123456\"");
        assertThat(composeConfig)
                .contains("127.0.0.1:3307:3306")
                .contains("127.0.0.1:6379:6379")
                .contains("redis-server\", \"--requirepass\", \"123456")
                .containsPattern("(?s)\\n  redis:.*?labels:\\R\\s+org\\.springframework\\.boot\\.ignore: true");
    }

    @Test
    void shouldKeepOneNonDestructiveSchemaScript() throws IOException {
        Path migrationDirectory = Path.of("src/main/resources/db/migration");
        List<String> sqlFiles;
        try (var paths = Files.list(migrationDirectory)) {
            sqlFiles = paths
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.toLowerCase(Locale.ROOT).endsWith(".sql"))
                    .sorted()
                    .toList();
        }

        String schema = Files.readString(migrationDirectory.resolve("schema.sql"), StandardCharsets.UTF_8);
        String normalizedSchema = schema.toLowerCase(Locale.ROOT);
        String applicationConfig = Files.readString(
                Path.of("src/main/resources/application.yml"), StandardCharsets.UTF_8);
        String readme = Files.readString(Path.of("../README.md"), StandardCharsets.UTF_8);

        assertThat(sqlFiles).containsExactly("schema.sql");
        assertThat(Pattern.compile("create table if not exists sys_")
                        .matcher(normalizedSchema)
                        .results()
                        .count())
                .isEqualTo(13);
        assertThat(normalizedSchema)
                .doesNotContain("drop table", "truncate table", "delete from", "replace into");
        assertThat(applicationConfig)
                .contains("mode: always")
                .contains("schema-locations: classpath:db/migration/schema.sql");
        assertThat(readme).doesNotContain("Flyway", "V2__init_sys_tables.sql");
    }
}
