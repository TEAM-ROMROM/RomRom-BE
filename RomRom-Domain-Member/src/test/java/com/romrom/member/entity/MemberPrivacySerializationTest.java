package com.romrom.member.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.Role;
import com.romrom.common.constant.SocialPlatform;
import com.romrom.common.privacy.ViewerPrincipal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.geolatte.geom.G2D;
import org.geolatte.geom.Point;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

// Member 응답: 본인·관리자 외에는 개인정보 null, 좌표 반올림 (필드는 유지)
class MemberPrivacySerializationTest {

  private static final List<String> PRIVATE_FIELDS = List.of(
      "email", "firebaseUid", "socialPlatform", "role", "isFirstLogin", "isItemCategorySaved", "isFirstItemPosted",
      "isMemberLocationSaved", "isRequiredTermsAgreed", "isMarketingInfoAgreed", "isActivityNotificationAgreed",
      "isChatNotificationAgreed", "isContentNotificationAgreed", "isTradeNotificationAgreed", "isDoNotDisturbEnabled",
      "doNotDisturbStartTime", "doNotDisturbEndTime", "suspendReason", "searchRadiusInMeters");

  private final ObjectMapper objectMapper = new ObjectMapper()
      .registerModule(new JavaTimeModule())
      .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

  private final Member owner = Member.builder()
      .memberId(UUID.randomUUID())
      .email("owner@example.com")
      .firebaseUid("kakao:1")
      .nickname("owner")
      .socialPlatform(SocialPlatform.KAKAO)
      .role(Role.ROLE_USER)
      .accountStatus(AccountStatus.ACTIVE_ACCOUNT)
      .suspendReason("reason")
      .searchRadiusInMeters(7500.0)
      .doNotDisturbStartTime(LocalTime.of(22, 0))
      .latitude(37.123456)
      .longitude(127.987654)
      .build();

  @AfterEach
  void clearViewer() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void anonymousViewerSeesNoPrivateValue() throws Exception {
    assertMasked(serialize(owner));
  }

  @Test
  void anotherMemberSeesNoPrivateValueEvenInsideLists() throws Exception {
    signIn(UUID.randomUUID(), "ROLE_USER");
    assertMasked(objectMapper.readTree(objectMapper.writeValueAsString(List.of(owner))).get(0));
  }

  @Test
  void ownerSeesEverything() throws Exception {
    signIn(owner.getMemberId(), "ROLE_USER");
    assertFull(serialize(owner));
  }

  @Test
  void adminSeesEverything() throws Exception {
    signIn(UUID.randomUUID(), "ROLE_ADMIN");
    assertFull(serialize(owner));
  }

  @Test
  void memberLocationCoordinatesAreRoundedForAnotherMemberOnly() throws Exception {
    MemberLocation location = MemberLocation.builder()
        .member(owner)
        .geom(new Point<>(new G2D(127.987654, 37.123456), CoordinateReferenceSystems.WGS84))
        .build();

    signIn(UUID.randomUUID(), "ROLE_USER");
    JsonNode otherView = objectMapper.readTree(objectMapper.writeValueAsString(location));
    assertThat(otherView.path("latitude").asDouble()).isEqualTo(37.12);
    assertThat(otherView.path("longitude").asDouble()).isEqualTo(127.99);
    assertThat(otherView.has("memberId")).isFalse();

    signIn(owner.getMemberId(), "ROLE_USER");
    JsonNode ownerView = objectMapper.readTree(objectMapper.writeValueAsString(location));
    assertThat(ownerView.path("latitude").asDouble()).isEqualTo(37.123456);
  }

  private void assertMasked(JsonNode memberJson) {
    PRIVATE_FIELDS.forEach(field -> assertThat(memberJson.path(field).isNull()).as(field).isTrue());
    assertThat(memberJson.path("nickname").asText()).isEqualTo("owner");
    assertThat(memberJson.path("accountStatus").asText()).isEqualTo("ACTIVE_ACCOUNT");
    assertThat(memberJson.path("latitude").asDouble()).isEqualTo(37.12);
    assertThat(memberJson.path("longitude").asDouble()).isEqualTo(127.99);
  }

  private void assertFull(JsonNode memberJson) {
    assertThat(memberJson.path("email").asText()).isEqualTo("owner@example.com");
    assertThat(memberJson.path("socialPlatform").asText()).isEqualTo("KAKAO");
    assertThat(memberJson.path("doNotDisturbStartTime").asText()).isEqualTo("22:00");
    assertThat(memberJson.path("latitude").asDouble()).isEqualTo(37.123456);
  }

  private JsonNode serialize(Member member) throws Exception {
    return objectMapper.readTree(objectMapper.writeValueAsString(member));
  }

  private void signIn(UUID memberId, String role) {
    ViewerPrincipal viewer = memberId::toString;
    SecurityContextHolder.getContext().setAuthentication(
        new UsernamePasswordAuthenticationToken(viewer, null, List.of(new SimpleGrantedAuthority(role))));
  }
}
