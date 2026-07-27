# Real-time Crypto Market Data Visualizer & Dual-Storage Trading Journal

> 외부 거래소(OKX)의 실시간 시세 데이터를 소켓 중계(Proxy) 방식으로 시각화하고, 메타데이터와 마크다운 본문을 분리 저장하는 매매일지 플랫폼

## Overview
- 개발 기간: 2025년 4월 ~ 2025년 6월
- 담당 역할: 개인 프로젝트 (백엔드 API/소켓 파이프라인, DB/파일 저장소, 프론트엔드 연동 전범위 구현)
- 기술 스택: Java 17, Spring Boot 3.4.5, Spring WebSocket (STOMP), Vue.js 3, MariaDB, Gradle

## Key Features

1. **외부 거래소(OKX) WebSocket 중계(Proxy) 파이프라인**
   - 클라이언트가 외부 API에 직접 다수 연결되는 구조를 피하고 API Key 노출을 방지하기 위해, 백엔드가 OKX WebSocket과 영구 세션을 유지하며 수신 데이터를 Spring STOMP(`/topic/ticker/*`, `/topic/candles/*`)로 클라이언트에 브로드캐스팅 처리.
2. **동시성 고려 구독 관리 및 자동 재연결 스케줄러**
   - 다수 클라이언트의 종목 구독 요청 시 중복 요청을 방지하도록 메모리 상에서 `ConcurrentHashMap.newKeySet()` 기반으로 관리.
   - 소켓 세션의 생존 확인을 위해 20초 주기 Ping/Pong Heartbeat를 수행하고, 단선 시 5초 후 자동 재연결 및 기존 구독 정보(`restoreSubscriptions`) 자동 복원.
3. **MariaDB + 파일 시스템 하이브리드 저장 구조**
   - 긴 텍스트와 이미지가 포함될 수 있는 매매일지 본문(`.md`)은 서버 로컬 파일시스템에 저장하고, 제목/작성일/파일경로 등 정형 데이터는 MariaDB `journal` 테이블에 분리 저장.
   - `AtomicLong`을 활용해 DB의 `MAX(fileid)` 값 기반으로 동시성 안전하게 고유 파일 ID를 생성하고 저장.
4. **실시간 차트 및 마크다운 매매일지 웹 UI**
   - Vue 3, `lightweight-charts`, `md-editor-v3`를 결합하여 실시간 캔들 차트 모니터링과 마크다운 기반 일지 작성/조회/수정/삭제(CRUD) UI 연동.

## Architecture

```mermaid
sequenceDiagram
    autonumber
    actor Client as Vue 3 Client
    participant Spring as Spring Boot (STOMP / Controller)
    participant Handler as OkxWebSocketHandler
    participant OKX as OKX External WS / REST API
    participant DB as MariaDB
    participant FS as Local FileSystem (.md)

    rect rgb(240, 248, 255)
    note over Client, OKX: 1. 실시간 시세 파이프라인 (WebSocket Proxy)
    Client->>Spring: STOMP 구독 요청 (/app/subscribe-ticker)
    Spring->>Handler: subscribeToTicker(instId)
    Handler->>OKX: Send WebSocket Subscribe JSON
    OKX-->>Handler: Push Raw Ticker Data
    Handler-->>Spring: Parse & SimpMessagingTemplate
    Spring-->>Client: Broadcast STOMP Message (/topic/ticker/{instId})
    end

    rect rgb(240, 255, 240)
    note over Client, FS: 2. 이중 저장소 매매일지 저장 (Dual Storage)
    Client->>Spring: POST /api/journal/save (filename, content, userid)
    Spring->>Spring: AtomicLong.incrementAndGet() -> fileid 생성
    Spring->>FS: Write File (./upload/md/{fileid}.md)
    Spring->>DB: INSERT INTO journal (userid, fileid, fileurl, filename)
    Spring-->>Client: Return JournalSaveResponse (journalId, fileid)
    end
```

## Technical Decisions

### 1. 클라이언트 직접 소켓 연결 대신 백엔드 WebSocket Proxy 구조 선택
- **문제**: 프론트엔드가 외부 거래소 소켓에 직접 연결할 경우 API 인증 정보 노출 위험이 있고, 여러 사용자 접속 시 클라이언트마다 외부 소켓 연결을 각각 맺어 네트워크 및 외부 API 쿼터 사용량이 비효율적으로 증가함.
- **선택**: Java 11 `HttpClient/WebSocket`을 활용해 백엔드(`OkxWebSocketHandler`)에서 단일 세션으로 외부 소켓을 수신하고, Spring STOMP 브로드캐스팅으로 프론트엔드에 중계하는 Proxy 구조 설계.
- **이유**: 외부 연동 접점을 백엔드로 단일화하여 중앙에서 데이터 파싱 및 구독 관리를 수행하고 클라이언트 단의 복잡성을 줄이기 위함.
- **구현**: `OkxWebSocketHandler`에서 `WebSocket.Listener`를 구현하여 `onText` 수신 데이터를 JsonNode로 처리한 후 `SimpMessagingTemplate.convertAndSend()`를 통해 토픽별로 전송.
- **결과**: 외부 API와의 소켓 연결을 백엔드가 전담 관리하는 중계 파이프라인 구현 완료. [검증 필요: 동시 사용자 증가 시 백엔드 CPU/메모리 사용량 및 딜레이 측정]

### 2. 소켓 연결 안정성 확보 (Heartbeat 및 자동 재연결)
- **문제**: 외부 거래소 WebSocket 연결이 네트워크 변동으로 끊어지거나, 유휴 상태에서 세션이 타임아웃되는 현상 발생.
- **선택**: `ScheduledExecutorService`를 이용한 Ping/Pong 메시지 전송 및 단선 시 재연결 스케줄러 구현.
- **이유**: 소켓 연결 상태를 지속 감지하고, 네트워크 장애 복구 시 사용자가 수동으로 재요청하지 않아도 이전 구독 상태가 유지되도록 보장하기 위함.
- **구현**: 20초 주기로 "ping" 문자열을 전송하는 Heartbeat 스레드를 가동하고, `onClose`/`onError` 발생 시 5초 후 `connectToOkx()`를 호출하도록 스케줄링. 연결 재성공(`onOpen`) 시 `subscribedTickers`와 `subscribedCandles`에 저장된 키를 기반으로 `restoreSubscriptions()` 호출.
- **결과**: 소켓 끊김 시 5초 후 자동 재연결 및 기존 종목 구독 상태 복원 로직 구현. [검증 필요: 재연결 성공률 및 소켓 복구 소요 시간 측정]

### 3. MariaDB + 로컬 파일 시스템 하이브리드 저장 구조
- **문제**: 매매일지는 긴 마크다운 텍스트와 이미지 링크 등을 포함하므로, RDBMS 테이블에 대용량 텍스트를 직접 저장할 경우 DB 백업/복구 및 인덱스 관리에 부담이 될 수 있음.
- **선택**: 메타데이터(제목, 작성자, 생성/수정일시, fileid, fileurl)는 MariaDB `journal` 테이블에, 본문 텍스트는 `./upload/md/{fileid}.md` 파일로 분리 저장.
- **이유**: RDBMS에는 검색과 조회에 필요한 정형 데이터만 유지하여 DB 입출력 부담을 최소화하고, 본문은 텍스트 파일 I/O로 빠르게 처리하기 위함.
- **구현**: `CommonController` 생성자에서 DB의 `SELECT MAX(fileid) FROM journal` 결과를 가져와 `AtomicLong idCounter`를 초기화. 저장 요청 시 `idCounter.incrementAndGet()`으로 파일 ID를 발급받아 `Files.write()`로 저장 후 DB에 메타데이터 `INSERT`.
- **결과**: 메타데이터 CRUD와 파일시스템 I/O가 연동된 매매일지 저장소 구축. [검증 필요: 대용량 텍스트 저장 시 DB 저장 대비 파일 I/O의 속도 차이 측정]

## Troubleshooting

### 1. 외부 소켓 재연결 시 클라이언트 구독 정보 누락 문제
- **원인**: 백엔드와 OKX 간의 외부 소켓이 끊긴 후 재연결되면, OKX 서버 측에서는 기존 세션의 구독 목록이 모두 초기화됨. 백엔드가 재연결만 수행하고 구독 요청을 다시 보내지 않으면 클라이언트가 데이터를 수신하지 못하는 문제 발생.
- **해결 방식**: 메모리 상에 활성화된 구독 정보를 추적하기 위해 `ConcurrentHashMap.newKeySet()`으로 `subscribedTickers` 및 `subscribedCandles`를 유지하도록 구현. 소켓이 재연결되어 `onOpen`이 호출되는 시점에 `restoreSubscriptions()` 메서드를 실행해 기존 구독 목록을 OKX 서버에 재전송함.
- **한계**: 백엔드 애플리케이션 자체가 재시작될 경우 메모리 내의 `subscribedTickers` 세션 정보가 사라지므로, 클라이언트 측에서 STOMP 재연결 시 구독 요청을 다시 보내는 비상 복구 로직이 추가적으로 요구됨.

## Tech Stack

| 구분 | 기술 | 사용 목적 |
|---|---|---|
| **Backend** | Java 17, Spring Boot 3.4.5 | 백엔드 핵심 애플리케이션 및 REST API 구축 |
| **Real-time** | Spring WebSocket (STOMP), HttpClient | OKX 소켓 수신 및 클라이언트 STOMP 메시지 브로드캐스팅 |
| **Database/Storage** | MariaDB, Local File System | 정형 메타데이터 관리 및 `.md` 마크다운 본문 파일 저장 |
| **Frontend** | Vue.js 3, Vuex, Vue Router | SPA UI 구성, 상태 관리 및 라우팅 |
| **Visualization** | Lightweight Charts, md-editor-v3 | 차트 데이터 시각화 및 마크다운 일지 에디터 제공 |

## What I Learned
1. **소켓 중계 시 Thread-safety 및 상태 관리의 중요성**: Multi-thread 환경에서 소켓 구독 상태를 공유할 때 `ConcurrentHashMap`과 `AtomicBoolean`을 활용하여 스레드 안전성을 확보하는 방식을 학습함.
2. **이중 저장소 적용 시 데이터 정합성 문제 인식**: 파일 시스템 쓰기와 DB INSERT/UPDATE가 별도의 트랜잭션으로 묶이지 않아, 파일 생성 후 DB 오류 발생 시 고립 파일이 생성될 수 있는 한계를 파악함.
3. **보안 체계의 구조적 필요성 인식**: 단순 Controller 단의 평문 비밀번호 검증은 보안에 매우 취약하며, Filter chain 기반의 `BCrypt` 암호화 및 JWT/세션 기반 인증 인프라가 필수적임을 체득함.

## Future Improvements
- **테스트 코드 도입**: Service, WebSocketHandler, Controller 단위 테스트(JUnit 5, Mockito) 작성 및 소켓 파이프라인 검증.
- **인증/보안 체계 강화**: Spring Security 필터 체계 가동, 비밀번호 `BCrypt` 암호화 저장, JWT 토큰 기반 접근 제어 구현.
- **트랜잭션 및 데이터 정합성 보완**: 파일 저장 실패 시 DB 롤백 처리 또는 예외 처리 보완, DB 삭제 시 파일 삭제 연동 예외 케이스 처리 강화.
- **메시지 브로커 도입을 통한 스케일아웃 고려**: 현 구조는 단일 인메모리 세션 관리 방식이므로, 향후 서버 다중화 시 Redis Pub/Sub 또는 RabbitMQ/Kafka 기반 메시지 브로커 구조 도입 검토.
- **부하 및 성능 측정**: Locust/k6 등을 활용한 소켓 동시 접속 테스트 및 Message TPS 측정 후 수치화된 개선 지표 확보.
