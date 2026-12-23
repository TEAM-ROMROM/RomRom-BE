package com.romrom.member.service;

import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.member.dto.MemberRequest;
import com.romrom.member.entity.Member;
import com.romrom.member.entity.MemberLocation;
import com.romrom.member.entity.mongo.LocationUsageSource;
import com.romrom.member.repository.MemberLocationRepository;
import com.romrom.member.repository.MemberRepository;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.geolatte.geom.G2D;
import org.geolatte.geom.Point;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class MemberLocationService {

  private final MemberRepository memberRepository;
  private final MemberLocationRepository memberLocationRepository;
  private final MemberLocationVerificationService memberLocationVerificationService;
  private final LocationUsageRecordService locationUsageRecordService;

  public MemberLocation getMemberLocationByMemberId(UUID memberId) {
    return memberLocationRepository.findByMemberMemberId(memberId)
        .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_LOCATION_NOT_FOUND));
  }

  /**
   * 사용자 위치 정보 저장 (인증 방식 있으면 동네 인증 기록, 없으면 미인증)
   */
  public void saveMemberLocation(MemberRequest request) {

    Member member = request.getMember();

    // PostGIS Point 객체 생성 (경도, 위도 -> EPSG:4326)
    Point<G2D> geom = new Point<>(new G2D(request.getLongitude(), request.getLatitude()), CoordinateReferenceSystems.WGS84);
    log.debug("EPSG:4326 Point 객체 생성완료: {}", geom);

    Optional<MemberLocation> optionalLocation = memberLocationRepository.findByMemberMemberId(member.getMemberId());

    if (optionalLocation.isPresent()) {
      log.debug("사용자 위치 정보를 업데이트합니다");
      updateMemberLocation(optionalLocation.get(), request, geom);
    } else {
      MemberLocation memberLocation = createMemberLocationEntity(request, geom);
      member.setIsMemberLocationSaved(true);
      memberRepository.save(member);
      memberLocationRepository.save(memberLocation);
    }
    locationUsageRecordService.recordCollection(member.getMemberId(), LocationUsageSource.MEMBER_LOCATION);
  }

  /**
   * 저장한 동네 위치 삭제: 위치 행 삭제 > 저장 여부 해제 (다음에 동네 인증 다시), 이용 확인자료는 6개월 보관
   */
  @Transactional
  public void deleteMemberLocation(Member member) {
    memberLocationRepository.findByMemberMemberId(member.getMemberId())
        .ifPresent(memberLocationRepository::delete);
    member.setIsMemberLocationSaved(false);
    memberRepository.save(member);
  }

  /**
   * MemberLocation 객체 생성
   */
  private MemberLocation createMemberLocationEntity(MemberRequest request, Point<G2D> geom) {
    MemberLocation memberLocation = MemberLocation.builder()
        .member(request.getMember())
        .geom(geom)
        .siDo(request.getSiDo())
        .siGunGu(request.getSiGunGu())
        .eupMyoenDong(request.getEupMyoenDong())
        .ri(request.getRi())
        .build();
    memberLocationVerificationService.applyVerification(memberLocation, request);
    return memberLocation;
  }

  /**
   * MemberLocation 업데이트
   */
  private void updateMemberLocation(MemberLocation memberLocation, MemberRequest request, Point<G2D> geom) {
    memberLocation.setGeom(geom);
    memberLocation.setSiDo(request.getSiDo());
    memberLocation.setSiGunGu(request.getSiGunGu());
    memberLocation.setEupMyoenDong(request.getEupMyoenDong());
    memberLocation.setRi(request.getRi());
    memberLocationVerificationService.applyVerification(memberLocation, request);
    memberLocationRepository.save(memberLocation);
  }

}
