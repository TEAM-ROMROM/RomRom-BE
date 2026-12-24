# GitHub 이슈 확인 방법 (gh CLI 인증 불필요)

`gh` CLI가 인증되지 않은 환경(`gh auth login` 미실행)에서도 GitHub 이슈/PR을 직접 조회할 수 있다.
PAT는 `~/.suh-template/config/config.json` 의 `github.global_pat` 에 저장돼 있으므로 이걸로 확인한다.

- PAT 경로: `config["github"]["global_pat"]` (주의: 최상위 `global_pat` 아님)
- 이슈 조회 시 GitHub REST API 직접 호출: `https://api.github.com/repos/{owner}/{repo}/issues/{번호}`
- 헤더: `Authorization: token {global_pat}`
- 한글/이모지 깨짐 방지를 위해 인라인 heredoc 대신 **임시 .py 파일로 작성 후 실행**한다
  (셸 훅이 heredoc을 망가뜨리는 경우가 있음)
- ⚠️ 이슈 라벨이 `✅ 작업완료`여도 실제 코드 구현이 완료됐다고 단정하지 말 것 —
  반드시 관련 코드를 직접 읽어 스펙 충족 여부를 검증한다 (예: #741은 라벨 완료였으나 payload 필드 미구현 상태였음)

---

# 태스크 처리 방식 (이슈 기반 작업 흐름)

하나의 이슈를 완료하려면 아래 순서를 반드시 따른다.
각 단계는 superpowers 스킬을 사용해 실행한다.

1. **이슈 생성** — `/cassiiopeia:suh-github` 스킬로 GitHub 이슈 생성
2. **브랜치 전략**
   - 기능 개선: `/init-worktree` 스킬로 워크트리 생성 후 작업
   - 버그 수정: main 브랜치에서 바로 작업
3. **구현** — superpowers 스킬 사용 (`/implement` 등)
4. **커밋** — `/commit` 스킬
5. **푸시** — `git push origin main` (또는 해당 브랜치)
6. **이슈 댓글** — `/report` + `/testcase` 결과 + `@suh-lab server build` 태그를 이슈 댓글로 포스팅
7. **이슈 라벨 변경** — `/cassiiopeia:suh-github` 스킬로 이슈 라벨을 `작업전` 또는 `작업중` → `작업완료` 로 변경
8. **배포** — `/changelog-deploy` 스킬로 deploy PR 생성 및 자동 배포

---

# Git 커밋 규칙

- **사용자가 명시적으로 요청한 경우에만** `git add`, `git commit` 실행 가능
- `git push`는 사용자가 명시적으로 요청한 경우에만 허용

# 코딩 스타일

## 변수명 규칙
- **변수명만 보고 무엇을 의미하는지 바로 알 수 있어야 한다**
- `key`, `value`, `config`, `cached`, `trimmed` 같은 common한 변수명 금지
- 역할과 맥락이 드러나는 구체적인 이름 사용
- 예시:
  - `key` → `configKey`, `value` → `configValue` 또는 `dbValue`/`cachedValue`
  - `config` → `latestVersionConfig`, `minimumVersionConfig`
  - `trimmed` → `trimmedVersion`
  - `VERSION_PATTERN` → `SEMVER_FORMAT_PATTERN`

# 테스트 예산

- **테스트 50개 미만, 다섯 종류만**: 돈(결제·크레딧·홍보 한도), 이용자 데이터 삭제·이전, 로그인·권한·개인정보 노출, 한 번 터진 큰 장애 재발 방지, 구조 규칙 한두 개
- 새 기능 확인은 일회용으로 돌리고 지운다

# 아키텍처 규칙 테스트

- 규칙 원본: `docs/architecture/rules/<id>.rule` (금지 패턴), `<id>.allow` (기존 위반 동결 목록)
- 판정: `RomRom-Web/src/test/java/architecture/ArchitectureRulesTest.java` — 새 위반이나 고쳐졌는데 목록에 남은 항목이 있으면 실패
- **`.allow`에는 줄을 추가하지 않는다.** 새 위반은 코드를 고친다. 고친 파일은 목록에서 지운다
- CI 배포 빌드(`ROMROM-BE-CICD-BLUEGREEN`)가 `./gradlew test -PexcludeTags=integration`으로 단위·규칙 테스트를 실행하고, 실패하면 배포를 중단한다
- 커밋 전 직접 실행: `./gradlew :RomRom-Web:test --tests 'architecture.ArchitectureRulesTest'` (전체 단위 테스트는 `./gradlew test -PexcludeTags=integration`)
- **`@SpringBootTest` 등 로컬 DB·Redis·Mongo가 필요한 테스트에는 `@Tag("integration")`을 붙인다.** 빠지면 CI에서 컨텍스트 기동 실패로 배포가 멈춘다
- 현재 규칙 22개: 컨트롤러 repository import, `{"error":..}` 직접 응답, `new ObjectMapper(`, `ResponseStatusException`, 토큰 원문 로그, 회원 이메일 원문 로그(`LogMaskUtil.maskEmail` 사용), SystemConfig 키 리터럴(`SystemConfigKeys` 사용), 소멸 도메인 `romrom.xyz`, 시간대 문자열 `"Asia/Seoul"`(`ServiceTimeZone` 사용), 운영 도메인 URL 문자열(`ServiceDomain` 사용), 도메인 모듈 간 repository 직접 import(모듈별 9개 규칙, 해당 도메인 Service 경유), 4xx 거절 직전 `log.error`(`log.warn` 사용), 회원 엔티티 좌표의 반올림 누락(`CoarseCoordinateSerializer`), 카카오 uid 접두사 재선언
- 로그 출력 단계 안전망: logback `%m`·suhlogger JUL 출력의 이메일은 자동 마스킹(`EmailMaskingMessageConverter`·`EmailMaskingJulFormatter`). 코드에서도 원문을 넘기지 않는다

# RomRom-BE 프로젝트 컨벤션

## 전체 API 컨벤션

### Response 원칙
- 프로젝트 전체적으로 Entity 객체를 DTO로 변환하지 않고 DB 값 그대로 Response에 담아서 전송
- 별도의 data class 변환 없이 JPA Entity를 직접 응답에 포함하는 것이 기본 원칙
- 일부 예외 케이스를 제외하면 Entity → DTO 매핑 없이 직접 반환

## Admin API 컨벤션

### DTO 규칙
- Admin 관련 Controller는 **하나의 Request(`AdminRequest`)와 하나의 Response(`AdminResponse`)**로 통일
- 도메인별로 별도 DTO를 만들지 않는다 (AdminReportRequest, AdminAnnouncementResponse 등 금지)
- 새로운 필드가 필요하면 `AdminRequest`/`AdminResponse`에 추가

### Response 구조
- 전체 원칙과 동일하게 Entity 객체를 그대로 Response에 포함
- 목록 조회 시 Page 정보(totalPages, totalElements, currentPage)는 Response에 포함
- **`success`, `message` 같은 처리 결과 필드는 사용하지 않는다** — HTTP 상태 코드(200 OK, 4xx, 5xx)로 성공/실패를 판단하고, 에러는 `@ControllerAdvice` + `CustomException`으로 처리

### API 엔드포인트 패턴
- **action 파라미터 사용 금지** — 기능별로 별도 URL 엔드포인트를 분리
- 모든 Admin API는 `POST` + `multipart/form-data` (`@ModelAttribute`) 형식으로 통일
- 예외: 파일 다운로드(`/api/admin/logs/download`, `/api/admin/logs/download-file`)는 브라우저 다운로드를 위해 `GET` + `@RequestParam` 허용
- 예: `POST /api/admin/reports/item-list`, `POST /api/admin/announcements/create`

### Admin Service 위치
- Admin 관련 Service는 `RomRom-Application` 모듈(`com.romrom.application.service`)에 위치
- 도메인 모듈(RomRom-Domain-*)에 Admin Service를 두지 않는다

## 모듈별 Entity/Repository 위치 규칙

### RomRom-Common 모듈
- **Entity**: `com.romrom.common.entity.postgres.*` 또는 `com.romrom.common.entity.mongo.*`
- **Repository**: `com.romrom.common.repository.*`
- 도메인별 서브패키지(`systemconfig/`, `member/` 등)를 Common 내에 만들지 않는다
- 예: `SystemConfig.java` → `common/entity/postgres/`, `SystemConfigRepository.java` → `common/repository/`

### 다른 도메인 모듈 (RomRom-Domain-*)
- 각 도메인 모듈 내에 자체 entity/repository 패키지를 유지한다
- Common 모듈의 규칙을 도메인 모듈에 적용하지 않는다

## API 문서화 (Swagger Docs) 컨벤션

### 필수 규칙: API 변경 시 Docs 인터페이스 동시 수정
- **API 동작이 변경되면 반드시 해당 `*ControllerDocs.java` 인터페이스도 함께 수정해야 한다**
- 각 Controller는 `*ControllerDocs` 인터페이스를 구현하며, Swagger 어노테이션은 Docs 인터페이스에 작성
- 예: `ItemController` → `ItemControllerDocs`, `MemberController` → `MemberControllerDocs`

### @ApiChangeLog 추가
- API 동작 변경 시 `@ApiChangeLogs` 배열 **최상단에** 새 `@ApiChangeLog` 항목 추가
- 필수 필드: `date` (YYYY.MM.DD), `author` (Author enum), `issueNumber`, `description`
- description은 변경된 동작을 간결하게 서술 (예: "UGC 필터링 적용으로 400 에러 응답 추가")

### @Operation description 업데이트
- 에러 응답 추가/변경 시 description에 해당 에러 케이스 설명 추가
- 새로운 필드 추가 시 필드 설명 및 예시 JSON 업데이트
- 동작 방식 변경 시 (차단 → 경고 등) description에 반영

### WebSocket 문서
- WebSocket 관련 변경은 `ChatWebSocketControllerDocs`의 `@Operation` description에 반영
- 페이로드 필드 추가/변경 시 "주요 필드" 목록과 예시 JSON 모두 업데이트

## 서버 초기화 로직
- 서버 기동 시 초기화 로직 추가는 **`SystemConfigService.onApplicationReady()`** 에서 추가
- Admin 계정 초기화는 `RomRomInitiation` (`ApplicationRunner`)에서 별도 관리

## Flyway 마이그레이션 컨벤션

### 필수 규칙: 테이블 존재 여부 체크
- **모든 SQL문은 반드시 테이블 존재 여부를 확인한 후 실행해야 한다**
- `ALTER TABLE`, `UPDATE`, `INSERT`, `DELETE` 등 테이블을 대상으로 하는 모든 SQL문은 `IF EXISTS` 체크로 감싸야 한다
- 테이블이 존재하지 않을 경우 `RAISE NOTICE`로 알림 처리

### 마이그레이션 파일 구조
- 경로: `RomRom-Web/src/main/resources/db/migration/`
- 네이밍: `V{버전}__설명.sql` (예: `V1_4_9__add_report_status_column.sql`)
- 모든 마이그레이션은 `DO $$ BEGIN ... EXCEPTION WHEN OTHERS THEN RAISE WARNING ... END $$;` 블록으로 감싸서 멱등성 보장
- 기존 마이그레이션 파일들을 참고하여 동일한 패턴 준수

### 예시 패턴
```sql
DO $$
BEGIN
    -- 컬럼 추가
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = '테이블명'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns WHERE table_name = '테이블명' AND column_name = '컬럼명'
    ) THEN
        ALTER TABLE 테이블명 ADD COLUMN 컬럼명 타입;
    END IF;

    -- 데이터 업데이트
    IF EXISTS (
        SELECT 1 FROM information_schema.tables WHERE table_name = '테이블명'
    ) THEN
        UPDATE 테이블명 SET ...;
    END IF;

EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING '오류 발생: %', SQLERRM;
END $$;
```
