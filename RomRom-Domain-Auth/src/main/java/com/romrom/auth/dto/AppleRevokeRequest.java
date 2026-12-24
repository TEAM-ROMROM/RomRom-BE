package com.romrom.auth.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString(exclude = "authorizationCode")
public class AppleRevokeRequest {

  // 앱 재인증으로 받은 1회용 코드
  private String authorizationCode;
}
