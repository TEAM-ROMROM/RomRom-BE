package com.romrom.application.config;

import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 탈퇴 정리 전용 스레드풀: 외부 저장소 장애가 탈퇴 응답·다른 비동기 작업에 번지지 않게 분리
 * 대기열이 차면 버림 > 작업 행은 이미 저장돼 있어 스케줄러가 재시도
 */
@Configuration
@Slf4j
public class WithdrawalCleanupExecutorConfig {

  public static final String EXECUTOR_NAME = "withdrawalCleanupExecutor";

  private static final int POOL_SIZE = 2;
  // 대기 작업 상한
  private static final int QUEUE_CAPACITY = 200;
  // 종료 시 남은 작업 대기 (초)
  private static final int AWAIT_TERMINATION_SECONDS = 30;

  @Bean(name = EXECUTOR_NAME)
  public Executor withdrawalCleanupExecutor() {
    ThreadPoolTaskExecutor cleanupExecutor = new ThreadPoolTaskExecutor();
    cleanupExecutor.setCorePoolSize(POOL_SIZE);
    cleanupExecutor.setMaxPoolSize(POOL_SIZE);
    cleanupExecutor.setQueueCapacity(QUEUE_CAPACITY);
    cleanupExecutor.setThreadNamePrefix("withdrawal-cleanup-");
    cleanupExecutor.setRejectedExecutionHandler((rejectedTask, executor) ->
        log.warn("[member withdrawal] cleanup queue full : left to scheduler retry"));
    cleanupExecutor.setWaitForTasksToCompleteOnShutdown(true);
    cleanupExecutor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
    return cleanupExecutor;
  }
}
