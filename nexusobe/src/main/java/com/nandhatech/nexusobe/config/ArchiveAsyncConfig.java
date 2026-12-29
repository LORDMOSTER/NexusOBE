package com.nandhatech.nexusobe.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.RejectedExecutionException;

@Configuration
@EnableAsync
public class ArchiveAsyncConfig {

    @Bean(name = "archiveExecutor")
    public ThreadPoolTaskExecutor archiveExecutor(ArchiveProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        int workers = props.getWorkers();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(props.getQueueCapacity());
        executor.setThreadNamePrefix("archive-worker-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setRejectedExecutionHandler((runnable, pool) -> {
            throw new RejectedExecutionException("queue full");
        });
        executor.initialize();
        return executor;
    }
}
