package com.romrom.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.romrom.application.config.WithdrawalCleanupExecutorConfig;
import com.romrom.application.event.WithdrawalCleanupRequestedEvent;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.EnableAsync;

// 탈퇴 응답: 정리 작업이 막혀도(저장소 장애) 이벤트 처리 호출은 바로 반환
class WithdrawalCleanupAsyncTest {

  @Test
  void cleanupListenerIsRunOnDedicatedExecutor() throws Exception {
    java.lang.reflect.Method listener = WithdrawnMemberCleanupProcessor.class
        .getMethod("onCleanupRequested", WithdrawalCleanupRequestedEvent.class);

    org.springframework.scheduling.annotation.Async async =
        listener.getAnnotation(org.springframework.scheduling.annotation.Async.class);

    assertThat(async).isNotNull();
    assertThat(async.value()).isEqualTo(WithdrawalCleanupExecutorConfig.EXECUTOR_NAME);
  }

  @Test
  void blockedCleanupDoesNotBlockTheCaller() {
    new ApplicationContextRunner()
        .withUserConfiguration(WithdrawalCleanupExecutorConfig.class, BlockingListenerConfig.class)
        .run(context -> {
          BlockingListener listener = context.getBean(BlockingListener.class);
          long startedAt = System.nanoTime();
          listener.onCleanupRequested(new WithdrawalCleanupRequestedEvent(UUID.randomUUID()));
          long callerWaitMilliseconds = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

          assertThat(callerWaitMilliseconds).isLessThan(1_000);
          assertThat(BlockingListener.STARTED.await(5, TimeUnit.SECONDS)).isTrue();
          BlockingListener.RELEASE.countDown();
        });
  }

  @Configuration
  @EnableAsync
  static class BlockingListenerConfig {
    @Bean
    BlockingListener blockingListener() {
      return new BlockingListener();
    }
  }

  // 실제 리스너와 같은 애노테이션 구성, 본문만 저장소 장애처럼 막힘
  static class BlockingListener {
    static final CountDownLatch STARTED = new CountDownLatch(1);
    static final CountDownLatch RELEASE = new CountDownLatch(1);

    @org.springframework.scheduling.annotation.Async(WithdrawalCleanupExecutorConfig.EXECUTOR_NAME)
    public void onCleanupRequested(WithdrawalCleanupRequestedEvent event) throws InterruptedException {
      STARTED.countDown();
      RELEASE.await(10, TimeUnit.SECONDS);
    }
  }
}
