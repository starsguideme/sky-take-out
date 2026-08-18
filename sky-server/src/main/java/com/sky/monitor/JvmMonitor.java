package com.sky.monitor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.util.List;

@Component
@Slf4j
public class JvmMonitor {

    @PostConstruct
    public void printJvmInfo() {
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memory.getHeapMemoryUsage();


        log.info("==================== JVM 启动信息 ====================");
        log.info("[JVM] 启动参数: {}", runtime.getInputArguments());
        log.info("[JVM] 堆-Xms: {} MB, 堆-Xmx: {} MB",
                heap.getInit() / 1024 / 1024,
                heap.getMax() / 1024 / 1024);
        log.info("[JVM] 堆-已用/已提交: {}/{} MB",
                heap.getUsed() / 1024 / 1024,
                heap.getCommitted() / 1024 / 1024);

        List<GarbageCollectorMXBean> gc = ManagementFactory.getGarbageCollectorMXBeans();
        for (GarbageCollectorMXBean g : gc) {
            log.info("[JVM] GC收集器: {}", g.getName());
        }

        log.info("[JVM] 可用处理器数: {}", Runtime.getRuntime().availableProcessors());
        log.info("======================================================");
    }
}
