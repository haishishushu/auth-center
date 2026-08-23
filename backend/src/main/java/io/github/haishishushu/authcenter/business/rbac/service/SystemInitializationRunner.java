package io.github.haishishushu.authcenter.business.rbac.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 启动时执行一次系统初始化检查；通过独立 Runner 调用事务服务，
 * 保证初始化在数据库结构准备完成后、服务对外提供服务之前完成。
 */
@Component
@RequiredArgsConstructor
public class SystemInitializationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SystemInitializationRunner.class);

    private final SystemInitializationService systemInitializationService;

    @Override
    public void run(ApplicationArguments args) {
        systemInitializationService.initializeIfAbsent();
        log.info("System initialization check completed");
    }
}
