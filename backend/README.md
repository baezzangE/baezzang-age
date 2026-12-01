# 동아리 사이트 백엔드

Spring Boot, Java 25, MySQL을 사용합니다.

## 실행

기존 MySQL의 `clubsite` 데이터베이스를 사용합니다. 데이터베이스가 없다면 아래 SQL로 생성하고 접근할 계정을 준비합니다.

```sql
CREATE DATABASE clubsite CHARACTER SET utf8mb4;
```

다음 환경 변수를 설정한 뒤 `./gradlew bootRun`으로 실행합니다.

| 변수                                          | 값                                                        |
| --------------------------------------------- | --------------------------------------------------------- |
| `DB_USERNAME`, `DB_PASSWORD`                  | MySQL 계정                                                |
| `DB_URL`                                      | 기본값은 `jdbc:mysql://localhost:3306/clubsite`           |
| `SMTP_HOST`, `SMTP_PORT`                      | SMTP 서버와 포트. 포트 기본값은 587                       |
| `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM` | SMTP 로그인과 발신 주소. 발신 주소 기본값은 SMTP 사용자명 |
| `SMTP_AUTH`, `SMTP_STARTTLS`                  | SMTP 인증과 STARTTLS 사용 여부. 둘 다 기본값은 true       |
| `ACTIVITY_PUBLISHER_EMAILS`                   | 활동 기록을 등록할 회원 이메일. 여러 주소는 쉼표로 구분   |
| `NOTION_ARCHIVE_URL`                          | 인증된 회원에게 제공할 Notion 페이지 주소                 |
| `SESSION_COOKIE_SECURE`                       | HTTPS 배포에서는 true                                     |

Hibernate가 시작 시 테이블을 준비합니다.

이메일 인증을 허용할 회원은 소문자 이메일로 DB에 등록합니다. 활동 등록 담당자도 회원으로 등록해야 합니다.

```sql
INSERT INTO club_account (email, code_attempts)
VALUES ('member@example.com', 0);
```

자료실 API는 인증된 사용자에게 링크를 제공합니다. Notion 페이지 자체의 열람 범위는 Notion 공유 설정에서 관리합니다.

## 프론트엔드 연동

프론트엔드와 API를 같은 오리진에서 제공하는 구성을 기준으로 합니다. 브라우저에서 세션 쿠키를 유지하고, POST 요청 전에 `GET /api/auth/csrf`에서 받은 `token`을 응답의 `headerName` 헤더에 담습니다. 로그인과 로그아웃 이후에는 토큰을 새로 조회합니다. 요청 본문은 JSON입니다.

| 요청                            | 입력 및 동작                                                                                                                                                                         |
| ------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `GET /api/activities/years`     | 활동 기록이 있는 연도 목록을 내림차순으로 조회                                                                                                                                       |
| `GET /api/activities?year=2026` | 선택한 연도의 활동을 최신순으로 조회                                                                                                                                                 |
| `POST /api/activities`          | 이메일 인증을 완료한 활동 등록 담당자 전용. `title`, `activityDate`(YYYY-MM-DD) 필수, `content`, `imageUrls` 선택. 사진은 이미 호스팅된 HTTP(S) URL을 배열에 담아 표시 순서대로 전달 |
| `POST /api/auth/email/request`  | `email`로 인증번호 요청. 등록된 주소에만 발송하며 재발송 간격은 60초                                                                                                                 |
| `POST /api/auth/email/verify`   | `email`, `code`로 회원 로그인. 인증번호는 5분간 유효하며 최대 5회 입력 가능                                                                                                          |
| `GET /api/archive`              | 회원 세션으로 Notion 링크를 `url` 필드에서 조회                                                                                                                                      |
| `POST /api/auth/logout`         | 세션 종료                                                                                                                                                                            |
| `GET /actuator/health`          | 애플리케이션 및 DB 상태 확인                                                                                                                                                         |

활동 응답의 `imageUrls`는 표시 순서대로 정렬된 배열입니다. 기존 클라이언트는 요청에 `imageUrl`을 사용해 한 장을 등록할 수 있고, 응답의 `imageUrl`에서 첫 사진을 읽을 수 있습니다.

## 기존 사진 데이터 이전

기존 MySQL에 연결해 서버를 실행하면 Hibernate가 `activity_image` 테이블을 생성합니다. 그다음 같은 데이터베이스에 [사진 이전 SQL](scripts/backfill-activity-images.sql)을 실행하면 기존 `activity.image_url` 값이 첫 번째 사진으로 복사됩니다. 이미 사진 행이 있는 게시물은 건너뜁니다. 이전 전에도 조회 API는 기존 사진을 반환합니다.

`./gradlew test`는 H2의 MySQL 호환 모드로 실행됩니다.

## 운영진 활동 관리

1. MySQL의 `club_account`에 운영진 이메일을 등록하고, 같은 주소를 `ACTIVITY_PUBLISHER_EMAILS`에 설정합니다. 인증번호를 받을 수 있도록 SMTP를 설정합니다.
2. Spring Boot를 다시 실행합니다. 같은 장비에서 프론트는 `cd frontend` 후 `CLUBSITE_API_ORIGIN=http://127.0.0.1:8080 node server.mjs`로 실행합니다. Windows PowerShell에서는 `$env:CLUBSITE_API_ORIGIN = 'http://127.0.0.1:8080'`을 먼저 실행한 뒤 `node server.mjs`를 실행합니다.
3. 브라우저에서 `http://127.0.0.1:3000/admin`을 열고 이메일로 받은 인증번호를 입력합니다.
4. 사진은 JPEG 또는 PNG를 한 게시글에 최대 10장까지 선택할 수 있습니다. 사진 한 장당 최대 4MiB입니다. 업로드한 사진과 활동 기록은 MySQL에 저장됩니다.

글쓰기 폼은 JSON `activity` 파트와 선택한 `photos` 파일 파트가 포함된 multipart 요청을 사용합니다. 등록은 `POST /api/activities`, 수정은 `PUT /api/activities/{id}`, 삭제는 `DELETE /api/activities/{id}`입니다. 수정 시 유지할 기존 사진 URL 배열을 `activity.imageUrls`에 넣습니다. 운영진 여부는 `GET /api/auth/session`의 `publisher`로 확인합니다.
