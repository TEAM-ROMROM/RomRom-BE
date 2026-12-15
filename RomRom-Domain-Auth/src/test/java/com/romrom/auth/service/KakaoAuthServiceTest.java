package com.romrom.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.auth.FirebaseAuth;
import com.romrom.auth.dto.KakaoFirebaseTokenRequest;
import com.romrom.common.exception.CustomException;
import com.romrom.member.repository.MemberRepository;
import java.util.Map;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

// 카카오 토큰 발급: 카카오가 확인한 값만 서버 claim에 기록
@ExtendWith(MockitoExtension.class)
class KakaoAuthServiceTest {

  private static final String VICTIM_EMAIL = "victim@example.com";

  @Mock OkHttpClient okHttpClient;
  @Spy ObjectMapper objectMapper = new ObjectMapper();
  @Mock MemberRepository memberRepository;
  @InjectMocks KakaoAuthService kakaoAuthService;

  private FirebaseAuth firebaseAuth;
  private MockedStatic<FirebaseAuth> firebaseAuthStatic;
  private String userInfoJson;
  private long tokenAppId = 111L;

  @BeforeEach
  void setUp() throws Exception {
    firebaseAuth = mock(FirebaseAuth.class);
    firebaseAuthStatic = mockStatic(FirebaseAuth.class);
    firebaseAuthStatic.when(FirebaseAuth::getInstance).thenReturn(firebaseAuth);
    lenient().when(firebaseAuth.createCustomToken(anyString(), anyMap())).thenReturn("custom-token");
    lenient().when(okHttpClient.newCall(any(Request.class))).thenAnswer(invocation -> {
      Request kakaoRequest = invocation.getArgument(0);
      String responseJson = kakaoRequest.url().encodedPath().endsWith("access_token_info")
          ? "{\"id\":42,\"app_id\":" + tokenAppId + "}"
          : userInfoJson;
      Call call = mock(Call.class);
      when(call.execute()).thenReturn(new Response.Builder()
          .request(kakaoRequest)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(ResponseBody.create(responseJson, MediaType.get("application/json")))
          .build());
      return call;
    });
    userInfoJson = userInfo("me@example.com", true, true);
  }

  @AfterEach
  void tearDown() {
    firebaseAuthStatic.close();
  }

  @Test
  void requestEmailNeverTouchesAMember() {
    userInfoJson = "{\"id\":42}";

    kakaoAuthService.issueFirebaseCustomToken(request(VICTIM_EMAIL));

    verifyNoInteractions(memberRepository);
    assertThat(issuedClaims()).doesNotContainValue(VICTIM_EMAIL).doesNotContainKey("kakaoEmail");
  }

  @Test
  void verifiedKakaoEmailAndIdBecomeServerClaims() {
    ReflectionTestUtils.setField(kakaoAuthService, "kakaoAppId", "111");

    kakaoAuthService.issueFirebaseCustomToken(request(VICTIM_EMAIL));

    assertThat(issuedClaims())
        .containsEntry("kakaoEmail", "me@example.com")
        .containsEntry("kakaoAppVerified", true);
  }

  @Test
  void unverifiedOrInvalidKakaoEmailIsDropped() {
    userInfoJson = userInfo("me@example.com", true, false);
    kakaoAuthService.issueFirebaseCustomToken(request(null));
    assertThat(issuedClaims()).doesNotContainKey("kakaoEmail");
  }

  @Test
  void tokenOfAnotherKakaoAppIsRejected() {
    ReflectionTestUtils.setField(kakaoAuthService, "kakaoAppId", "111");
    tokenAppId = 222L;

    assertThatThrownBy(() -> kakaoAuthService.issueFirebaseCustomToken(request(null)))
        .isInstanceOf(CustomException.class);
    verifyNoInteractions(firebaseAuth);
  }

  @Test
  void withoutConfiguredAppIdTheClaimsAreMarkedUnverified() {
    kakaoAuthService.issueFirebaseCustomToken(request(null));

    assertThat(issuedClaims()).containsEntry("kakaoAppVerified", false);
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> issuedClaims() {
    ArgumentCaptor<Map<String, Object>> claimsCaptor = ArgumentCaptor.forClass(Map.class);
    try {
      verify(firebaseAuth).createCustomToken(eq("kakao:42"), claimsCaptor.capture());
    } catch (Exception firebaseException) {
      throw new AssertionError(firebaseException);
    }
    return claimsCaptor.getValue();
  }

  private String userInfo(String email, boolean isValid, boolean isVerified) {
    return "{\"id\":42,\"kakao_account\":{\"email\":\"" + email + "\",\"is_email_valid\":" + isValid
        + ",\"is_email_verified\":" + isVerified + "}}";
  }

  private KakaoFirebaseTokenRequest request(String email) {
    return KakaoFirebaseTokenRequest.builder().accessToken("kakao-access-token").email(email).build();
  }
}
