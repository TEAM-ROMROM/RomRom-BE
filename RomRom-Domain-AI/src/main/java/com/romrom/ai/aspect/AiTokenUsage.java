package com.romrom.ai.aspect;

import com.google.genai.types.EmbedContentResponse;
import com.google.genai.types.GenerateContentResponse;

/**
 * AI 호출 1건의 사용량과 추정 비용: Vertex 응답 > 호출 스레드에 보관 > 기록 Aspect 가 꺼냄 (#906)
 * 단가: Vertex AI 공개 가격표 (gemini-3.1-flash-lite us-central1, 텍스트 임베딩 글자당). 모델을 바꾸면 함께 변경
 */
public record AiTokenUsage(Integer inputTokens, Integer outputTokens, Integer inputCharacters,
    Double estimatedCostUsd) {

  private static final double GENERATION_INPUT_USD_PER_MILLION_TOKENS = 0.275;
  private static final double GENERATION_OUTPUT_USD_PER_MILLION_TOKENS = 1.65;
  private static final double EMBEDDING_USD_PER_THOUSAND_CHARACTERS = 0.000025;

  private static final ThreadLocal<AiTokenUsage> CURRENT = new ThreadLocal<>();

  public static void rememberGeneration(GenerateContentResponse response) {
    response.usageMetadata().ifPresent(usage -> {
      int inputTokens = usage.promptTokenCount().orElse(0);
      // 생각 토큰도 출력 단가
      int outputTokens = usage.candidatesTokenCount().orElse(0) + usage.thoughtsTokenCount().orElse(0);
      double cost = (inputTokens * GENERATION_INPUT_USD_PER_MILLION_TOKENS
          + outputTokens * GENERATION_OUTPUT_USD_PER_MILLION_TOKENS) / 1_000_000;
      CURRENT.set(new AiTokenUsage(inputTokens, outputTokens, null, cost));
    });
  }

  public static void rememberEmbedding(String text, EmbedContentResponse response) {
    // 과금 글자 수 (응답에 없으면 공백 제외 글자 수)
    int characters = response.metadata().flatMap(metadata -> metadata.billableCharacterCount())
        .orElseGet(() -> text.replaceAll("\\s", "").length());
    CURRENT.set(new AiTokenUsage(null, null, characters,
        characters * EMBEDDING_USD_PER_THOUSAND_CHARACTERS / 1_000));
  }

  /** 보관한 사용량을 꺼내고 비움 (없으면 null) */
  public static AiTokenUsage take() {
    AiTokenUsage usage = CURRENT.get();
    CURRENT.remove();
    return usage;
  }
}
