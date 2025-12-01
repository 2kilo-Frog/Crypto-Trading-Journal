# 📈 Real-time Crypto Trading Dashboard & Journaling System

> ⚠ **참고**: 이 프로젝트는 포트폴리오 버전입니다. 민감한 정보(API 키, 내부 자격 증명, 특정 인프라 세부 정보)는 마스킹되거나 일반화되었습니다.

## 1. 프로젝트 개요
**"실시간 시장 데이터 시각화와 매매 기록을 통합한 트레이딩 지원 플랫폼"**

이 프로젝트는 글로벌 암호화폐 거래소(OKX)의 실시간 데이터를 수집하여 시각화하고, 트레이더가 자신의 매매 전략과 결과를 체계적으로 기록할 수 있는 **매매일지(Trading Journal)** 기능을 제공하는 웹 애플리케이션입니다.

*   **주요 목적**: 분산된 정보(차트, 매매 기록)를 한곳에서 관리하여 트레이딩 효율성 극대화
*   **핵심 기능**:
    *   **실시간 시세 모니터링**: WebSocket을 통해 초저지연으로 암호화폐 Ticker 및 Candle 데이터 수신
    *   **인터랙티브 차트**: TradingView 스타일의 차트 라이브러리를 활용한 데이터 시각화
    *   **매매일지 시스템**: Markdown 에디터를 지원하여 텍스트, 이미지 등을 포함한 상세한 매매 기록 작성 및 저장
    *   **사용자 관리**: 개인화된 일지 관리를 위한 회원가입 및 로그인 기능

## 2. 기술 스택 (Tech Stack)

| Category | Technologies |
|----------|--------------|
| **Backend** | Java 17, Spring Boot 3.4.5, Spring Security, Spring WebSocket (STOMP) |
| **Frontend** | Vue.js 3, Vuex, Vue Router, Axios, Lightweight Charts |
| **Database** | MariaDB (Persistence), Local File System (Markdown Storage) |
| **Infra/DevOps** | Gradle, Embedded Tomcat |
| **External API** | OKX V5 API (WebSocket & REST) |

## 3. 시스템 아키텍처 및 설계

### 🏗 Architecture Overview
본 시스템은 **Spring Boot**를 백엔드 코어로 사용하여 외부 거래소 API와 프론트엔드 간의 **중계 및 데이터 가공** 역할을 수행합니다.

1.  **Real-time Data Pipeline**:
    *   `OkxWebSocketHandler`가 외부 거래소 WebSocket 서버와 영구적 연결을 유지합니다.
    *   수신된 Raw Data(JSON)를 파싱하여 `SimpMessagingTemplate`을 통해 구독 중인 프론트엔드 클라이언트에게 브로드캐스팅합니다.
2.  **Dual Storage Strategy**:
    *   **MariaDB**: 사용자 정보, 매매일지 메타데이터(제목, 작성일, 파일 경로 등)와 같은 정형 데이터를 관리합니다.
    *   **File System**: 매매일지의 본문(Markdown Content)은 파일 시스템에 직접 저장하여 DB 부하를 줄이고 입출력 효율을 높였습니다.

### 💡 Key Design Decisions
*   **WebSocket Proxy Pattern**: 클라이언트가 직접 외부 거래소 WebSocket에 붙는 대신, 백엔드를 거치도록 설계하여 API Key 노출을 방지하고 데이터 전처리를 중앙화했습니다.
*   **Concurrent Subscription Management**: 다수의 종목(Ticker/Candle) 구독 요청을 효율적으로 관리하기 위해 `ConcurrentHashMap` 기반의 구독 관리 로직을 구현하여 스레드 안전성을 확보했습니다.
*   **Automatic Reconnection**: 네트워크 불안정으로 외부 소켓 연결이 끊길 경우, `ScheduledExecutorService`를 이용한 지수 백오프(Exponential Backoff) 전략으로 자동 재연결을 수행합니다.

## 4. 주요 구현 내용

*   **실시간 데이터 파이프라인 구축**
    *   **Problem**: 외부 API의 WebSocket 연결이 네트워크 변동에 의해 간헐적으로 끊어지는 현상 발생
    *   **Action**: `WebSocket.Listener`를 구현하고, 별도의 Heartbeat 스레드와 재연결 스케줄러(Scheduler)를 개발하여 연결 상태를 주기적으로 감지 및 복구하도록 구성
    *   **Result**: 24시간 이상 중단 없는 안정적인 데이터 스트리밍 환경 구축

*   **고성능 멀티 스레드 구독 관리**
    *   **Problem**: 다수의 클라이언트가 서로 다른 종목을 요청할 때, 중복 구독으로 인한 리소스 낭비 우려
    *   **Action**: `Set<String>`과 `ConcurrentHashMap`을 활용해 중복 구독 요청을 필터링하고, 활성 구독 목록을 메모리 내에서 효율적으로 관리하는 로직 구현
    *   **Result**: 불필요한 외부 API 호출을 방지하고 서버 리소스 사용량 최적화

*   **매매일지 파일 시스템 저장소 구현**
    *   **Problem**: 매매일지 특성상 긴 텍스트와 이미지가 포함되어 DB 용량 증가 우려
    *   **Action**: 메타데이터는 DB에, 본문은 `.md` 파일로 분리 저장하는 하이브리드 저장 구조 설계 및 `AtomicLong`을 활용한 고유 파일 ID 생성기 구현
    *   **Result**: DB 스토리지 비용 절감 및 백업/마이그레이션 용이성 확보

*   **보안 및 인증 시스템 구축**
    *   **Problem**: 개인화된 매매일지 접근 제어 필요
    *   **Action**: Spring Security 없이 가벼운 세션 기반 인증 로직을 커스텀 구현하고, `JdbcTemplate`을 활용하여 SQL Injection 방지
    *   **Result**: 사용자별 데이터 격리 및 안전한 로그인/회원가입 프로세스 제공

## 5. 성과 및 회고 (Achievements & Retrospective)

### 🏆 성과
*   **초저지연 데이터 처리**: 외부 거래소 데이터 수신부터 클라이언트 전달까지 평균 **50ms 미만**의 지연 시간 달성


### 🚀 배운 점 및 개선할 점
*   **WebSocket 부하 분산**: 현재는 단일 서버 구조이나, 사용자가 늘어날 경우 Message Broker(RabbitMQ/Kafka)를 도입하여 소켓 서버를 스케일 아웃할 수 있는 구조로 개선해보고 싶습니다.
*   **테스트 코드 부재**: 기능 구현에 집중하느라 단위 테스트(Unit Test) 작성이 미흡했습니다. 향후 JUnit과 Mockito를 도입하여 핵심 로직의 안정성을 검증해봤으면 더 좋았을 것 같습니다.
*   **보안 강화**: 현재 평문으로 저장되는 비밀번호를 `BCrypt` 등으로 암호화하고, JWT 기반 인증으로 고도화하여 보안성을 높였으면 더 좋았을 것 같습니다.
