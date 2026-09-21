package com.sky.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableAsync
public class ThreadPoolConfig {

    /**
     * 构建 ThreadPoolTaskExecutor 的公共方法
     * 4 个线程池只有 core/max/queue/prefix 不同，其余配置完全一致
     */
    private ThreadPoolTaskExecutor buildExecutor(int corePoolSize,
                                                 int maxPoolSize,
                                                 int queueCapacity,
                                                 String threadNamePrefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);

        // 队列满、线程也满时，回退到调用者线程执行，减缓任务提交速度
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());

        // 空闲线程超过 keepAliveSeconds 会被释放
        executor.setAllowCoreThreadTimeOut(true);
        executor.setKeepAliveSeconds(60);

        // 容器关闭时：等待正在执行的任务完成（最多 60 秒）再关闭
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);

        // 不用手动 initialize()，Spring 会自动调用 afterPropertiesSet()
        return executor;
    }

    /**
     * 订单相关异步任务
     */
    @Bean(name = "orderTaskExecutor")
    @Primary   // 作为 @Async 默认执行器，避免 @EnableAsync 找不到默认 Bean
    public ThreadPoolTaskExecutor orderTaskExecutor() {
        return buildExecutor(3, 5, 20, "order-task-");
    }

    /**
     * 报表相关异步任务
     */
    @Bean(name = "reportTaskExecutor")
    public ThreadPoolTaskExecutor reportTaskExecutor() {
        return buildExecutor(2, 3, 10, "report-task-");
    }

    /**
     * 通用异步任务
     */
    @Bean(name = "commonTaskExecutor")
    public ThreadPoolTaskExecutor commonTaskExecutor() {
        return buildExecutor(2, 4, 8, "common-task-");
    }

    /**
     * 状态相关异步任务
     */
    @Bean(name = "stateTaskExecutor")
    public ThreadPoolTaskExecutor stateTaskExecutor() {
        return buildExecutor(2, 3, 6, "state-task-");
    }

    /**
     * 定时任务调度器
     * 名字用 taskScheduler，Spring 默认找这个
     * poolSize 从 1 提到 4，避免某个定时任务执行过久阻塞其他定时任务
     */
    @Bean(name = "taskScheduler")
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("sky-scheduler-");

        // 容器关闭时：先等正在跑的任务完成（最多 60 秒）再关
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(60);

        // 同样不用手动 initialize()
        return scheduler;
    }
}