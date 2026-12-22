package com.romrom.member.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.romrom.common.privacy.CoarseCoordinateSerializer;
import com.romrom.common.privacy.ProfileOwned;
import com.romrom.common.constant.LocationVerificationMethod;
import com.romrom.common.entity.postgres.BasePostgresEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import org.geolatte.geom.G2D;
import org.geolatte.geom.Point;

@Entity
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@ToString(callSuper = true)
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class MemberLocation extends BasePostgresEntity implements ProfileOwned {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID memberLocationId;

  @JsonIgnore
  @ManyToOne(fetch = FetchType.LAZY)
  private Member member;

  // 경도와 위도를 PostGIS Point 타입으로 저장
  @Column(columnDefinition = "geography(Point, 4326)", nullable = false)
  @JsonIgnore
  private Point<G2D> geom;

  // 시/도 (서울특별시, 경기도)
  @Column(nullable = false)
  private String siDo;

  // 시/군/구 (강남구, 구리시)
  @Column(nullable = false)
  private String siGunGu;

  // 읍/면/동 (대치1동, 교문1동)
  @Column(nullable = false)
  private String eupMyoenDong;

  // 리
  private String ri;

  // 동네 인증 시각 (만료 없음, null > 미인증: 인증 방식 없이 저장한 위치·#858 이전 저장분)
  private LocalDateTime locationVerifiedAt;

  // 동네 인증 방식 (미인증 > null)
  @Enumerated(EnumType.STRING)
  private LocationVerificationMethod locationVerificationMethod;

  // 동네 인증 여부 (앱 인증 상태 단일 원본)
  @JsonProperty(value = "isLocationVerified", access = JsonProperty.Access.READ_ONLY)
  public Boolean getIsLocationVerified() {
    return locationVerifiedAt != null;
  }

  // 좌표 반올림 예외 판정(본인·관리자)용, 응답 필드 아님
  @JsonIgnore
  @Override
  public UUID getMemberId() {
    return member != null ? member.getMemberId() : null;
  }

  @JsonSerialize(using = CoarseCoordinateSerializer.class)
  public Double getLongitude() {               // 경도 (X)
    return (geom != null) ? geom.getPosition().getLon() : null;
  }

  @JsonSerialize(using = CoarseCoordinateSerializer.class)
  public Double getLatitude() {                // 위도 (Y)
    return (geom != null) ? geom.getPosition().getLat() : null;
  }

  /**
   * 전체 주소를 "시도 시군구 읍면동" 형식의 문자열로 반환합니다.
   * 리(ri)가 있는 경우 포함합니다.
   */
  public String getFullAddress() {
    StringBuilder sb = new StringBuilder();
    sb.append(siDo).append(" ").append(siGunGu).append(" ").append(eupMyoenDong);
    if (ri != null && !ri.isBlank()) {
      sb.append(" ").append(ri);
    }
    return sb.toString();
  }
}
