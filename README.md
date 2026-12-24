# sitequote-billing

[sitequote](https://github.com/xoxoworld/sitequote)의 **기성금 청구 서비스**입니다. 공사가 진행된 만큼 공사비를 회차별로 청구할 때 금액을 계산하고 저장합니다. sitequote API만 서명한 요청으로 부르는 내부 서비스이고, 브라우저는 이 서비스를 직접 부르지 않습니다.

설계: [10단계 설계 문서](https://github.com/xoxoworld/sitequote/blob/main/docs/superpowers/specs/2026-12-21-stage10-progress-billing-design.md)

**기술** · Java 21 · Spring Boot 4.2 · Spring Web MVC · Spring Data JPA · Flyway · PostgreSQL 17 · Bean Validation · Actuator · JUnit 5 · Testcontainers · Docker · GitHub Actions · Render

## 금액 규칙

- 공종별 누적 기성 = 공종 금액 × 진행률 ÷ 100(내림). 이번 공급가액 = 누적 합계 − 앞선 회차 합계. 화면의 단순 평균 진행률이 아니라 **공종 금액으로 가중**하므로 작은 공종이 끝났다고 과다 청구되지 않습니다.
- 공종 누적은 줄지 않습니다: `max(금액 × 진행률, 직전 회차의 그 공종 누적)`. 진행률을 낮추거나 공종 금액이 줄어도 그 줄은 0원이고, 공사가 더 진행돼 계산값이 이미 청구한 누적을 넘을 때부터 다시 청구됩니다. 회차 줄은 음수가 되지 않습니다.
- 부가세는 10%(내림), 계약금은 회차마다 `기성 총액 × 받은 계약금 ÷ 계약 총액`만큼 차감합니다. 계약이 바뀐 뒤에는 남은 계약금이 남은 계약 금액 안에 들어가도록 그보다 더 차감할 수 있습니다.
- 모든 공종이 100%이거나 누적이 계약 공급가액에 닿은 마지막 회차는 남은 부가세 · 계약금을 그대로 가져가서, **회차를 어떻게 나눠도 합계가 계약 총액과 받은 계약금에 정확히 맞습니다**(무작위 200가지 분할, 진행률 하락 · 계약 변경을 섞은 300가지로 테스트). 모든 공종을 이미 청구한 금액까지 감액하면 청구할 회차가 없어 부가세 끝전 몇 원은 정산되지 않습니다.
- 금액은 원 단위 `long`, 입력은 0 ~ 2^53 − 1(sitequote의 JavaScript가 정확히 읽는 범위). 넘칠 수 있는 곱은 `BigInteger`로 계산합니다.

## 동시성 · 멱등성

- 같은 판의 청구는 계약 행을 `SELECT … FOR UPDATE`로 잠근 뒤 처리합니다. 10개를 동시에 보내도 1건만 생깁니다.
- `Idempotency-Key`가 같고 본문도 같으면 처음 만든 청구를 200으로 돌려주고, 본문이 다르면 422입니다.
- 금액 합계 · 상태 · 회차 번호는 DB CHECK와 유일 제약으로도 막습니다.

## 계약 변경 (차수)

sitequote에서 고객이 계약 변경(설계 변경 · 추가 공사)을 승인하면 계약 차수가 1씩 오릅니다. billing에 따로 알리지 않고, **다음 청구 요청의 `contract.revision`** 으로 새 금액을 받습니다. 두 서비스에 동시에 쓰지 않고 원본(sitequote)의 차수로 맞추는 방식입니다. 계약 행을 잠근 뒤:

- 요청 차수가 더 높으면: 새 공급가액이 유효 회차 공급가액 합 이상이고, 각 공종 금액이 그 공종에 이미 청구한 누적 이상이면 계약 금액 · 차수를 바꿉니다. 아니면 409 `contract_below_claimed`. 남은 계약 금액보다 많은 계약금은 막지 않습니다. 들어가는 만큼만 차감하고, 남은 계약금은 요약의 `remainingDeposit`으로 보입니다(sitequote가 발송 전에 먼저 확인합니다).
- 요청 차수가 더 낮으면: 늦게 도착한 요청이므로 409 `stale_contract`.
- 차수가 같은데 금액이 다르면: 409 `contract_mismatch`.
- `revision`이 없으면 0입니다. 같은 `Idempotency-Key`의 재전송은 차수 비교보다 먼저 처리해, 계약이 바뀌기 전에 보낸 요청의 재시도도 원래 회차를 돌려받습니다.

## 내부 API (`/internal/v1`, 모두 서명 필요)

| 메서드 · 경로 | 하는 일 |
| --- | --- |
| `POST /claims` + `Idempotency-Key` | 다음 회차 만들기 (201, 재전송이면 200) |
| `GET /tenants/{t}/versions/{v}/claims` | 회차 목록과 요약 |
| `POST /tenants/{t}/claims/{id}/paid` | 입금 확인 |
| `POST /tenants/{t}/claims/{id}/cancel` | 가장 최근 회차 취소(입금 전만) |
| `POST /tenants/{t}/reset` | 데모 초기화가 지운 판들의 청구 삭제 |
| `GET /actuator/health` | 공개, DB까지 확인 |

오류는 항상 `{"code": "...", "message": "..."}`입니다(`invalid_request`, `nothing_to_claim`, `trades_mismatch`, `unauthorized`, `not_found`, `contract_mismatch`, `stale_contract`, `contract_below_claimed`, `invalid_state`, `not_latest`, `idempotency_conflict`, 예상하지 못한 오류는 `internal`).

### 서명

```
X-Billing-Timestamp: <유닉스 초>
X-Billing-Signature: hex(HMAC-SHA256(secret, ts + "\n" + METHOD + "\n" + path + "\n" + hex(sha256(body))))
```

시각 차이 5분 초과 · 본문 변조 · 다른 경로로 재전송은 401입니다. 비교는 상수 시간입니다. 요청마다 `X-Request-Id`를 로그(JSON 한 줄)와 응답 헤더에 남깁니다.

## 로컬 실행 · 테스트

Docker Desktop을 켠 뒤:

```bash
./gradlew test                      # Testcontainers가 PostgreSQL 17을 띄움 (68개)
docker compose up -d db             # 앱을 직접 띄울 때의 DB (5434)
BILLING_HMAC_SECRET=$(openssl rand -hex 32) ./gradlew bootRun
docker compose stop
```

## 환경 값

| 이름 | 설명 |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<host>/<db>?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` · `SPRING_DATASOURCE_PASSWORD` | DB 계정 |
| `BILLING_HMAC_SECRET` | sitequote와 같은 값, 32자 이상. 없으면 시작하지 않음 |
| `PORT` | Render가 넣음 (기본 8080) |

## 배포 · 메모리

Render 무료 웹 서비스(Docker)에 배포합니다. 무료 인스턴스가 512 MB라서 JVM을 `-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1`, Tomcat 스레드 20개로 줄였습니다.

| 측정 | 값 |
| --- | --- |
| 로컬 Docker, 메모리 512 MB 제한, 기동 직후 | 216.6 MiB, 기동 2.8초 (2026-12-21) |
| Render 배포 후 | 무료 플랜 Metrics에 메모리 그래프가 나오지 않아 측정하지 못함. 512 MB 안에서 기동 · 청구 · 입금 확인 정상 (2026-12-22) |
