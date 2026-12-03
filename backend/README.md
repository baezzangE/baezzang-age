# 동아리 사이트 백엔드

Spring Boot, Java 25, MySQL을 사용합니다.

## 실행

기존 MySQL의 `clubsite` 데이터베이스를 사용합니다. 데이터베이스가 없다면 아래 SQL로 생성하고 접근할 계정을 준비합니다.

```sql
CREATE DATABASE clubsite CHARACTER SET utf8mb4;
```

다음 환경 변수를 설정한 뒤 `./gradlew bootRun`으로 실행합니다.

| 변수 | 값 |
| --- | --- |
| `DB_USERNAME`, `DB_PASSWORD` | MySQL 계정 |
| `DB_URL` | 기본값은 `jdbc:mysql://localhost:3306/clubsite` |
| `SMTP_HOST`, `SMTP_PORT` | SMTP 서버와 포트. 포트 기본값은 587 |
| `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM` | SMTP 로그인과 발신 주소. 발신 주소 기본값은 SMTP 사용자명 |
| `SMTP_AUTH`, `SMTP_STARTTLS` | SMTP 인증과 STARTTLS 사용 여부. 둘 다 기본값은 true |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | 최초 관리자 생성용 이메일과 비밀번호. 비밀번호는 12자 이상이며 UTF-8 기준 최대 72바이트 |
| `ARCHIVE_DIRECTORY` | 인증된 회원에게 제공할 자료 파일을 보관하는 서버 폴더의 절대 경로 |
| `SESSION_COOKIE_SECURE` | HTTPS 배포에서는 true |

Hibernate가 시작 시 테이블을 준비합니다.

Spring Boot의 자료실 이메일 인증을 허용할 회원은 소문자 이메일로 DB에 등록합니다.

```sql
INSERT INTO club_account (email, code_attempts)
VALUES ('member@example.com', 0);
```

관리자는 `/admin`에 로그인한 뒤 **자료집 관리**에서 연도와 학년을 선택해 과목을 추가·수정·삭제합니다. 과목을 저장할 때 연도, 학년, 학기와 표 순서를 고르고 중간고사와 기말고사 파일을 각각 첨부합니다. 과목과 첨부 파일은 MySQL에 저장됩니다. 연도와 학년이 없던 기존 과목은 2026년 1학년에 배치되며, 수정 화면에서 옮길 수 있습니다. 인증한 회원이 학년을 선택하면 같은 학기·과목의 첨부가 시험별로 모여 오래된 연도부터 표시됩니다. PDF, PNG, JPEG, GIF는 브라우저에서 열 수 있으며, 다른 형식은 파일로 내려받습니다.

기존에 `ARCHIVE_DIRECTORY`를 사용했다면 파일과 과목을 읽는 기능도 유지됩니다. 폴더는 웹 공개 경로 밖에 두고 Spring Boot 실행 계정에 읽기 권한을 부여합니다. 하위 폴더, 점으로 시작하는 파일, 심볼릭 링크는 목록에 표시되지 않습니다.

같은 폴더의 `.catalog.json`에 과목과 시험별 파일을 등록하면 2026년 1학년의 1학기·2학기 표에 표시됩니다. `midterm`과 `finalExam`에는 폴더에 있는 파일 이름을 그대로 입력합니다.

```json
{
  "firstSemester": [
    {
      "name": "과목명",
      "professor": "교수명",
      "midterm": ["중간고사.pdf"],
      "finalExam": ["기말고사.pdf"],
      "memo": "참고 사항"
    }
  ],
  "secondSemester": []
}
```

## 프론트엔드 연동

프론트엔드와 API를 같은 오리진에서 제공하는 구성을 기준으로 합니다. 브라우저에서 세션 쿠키를 유지하고, POST 요청 전에 `GET /api/auth/csrf`에서 받은 `token`을 응답의 `headerName` 헤더에 담습니다. 로그인과 로그아웃 이후에는 토큰을 새로 조회합니다. 요청 본문은 JSON입니다.

| 요청 | 입력 및 동작 |
| --- | --- |
| `GET /api/activities/years` | 활동 기록이 있는 연도 목록을 내림차순으로 조회 |
| `GET /api/activities?year=2026` | 선택한 연도의 활동을 최신순으로 조회 |
| `POST /api/activities` | 관리자 로그인 세션 필요. `title`, `activityDate`(YYYY-MM-DD) 필수, `content`, `imageUrls` 선택. 사진은 이미 호스팅된 HTTP(S) URL을 배열에 담아 표시 순서대로 전달 |
| `POST /api/auth/email/request` | `email`로 인증번호 요청. 등록된 주소에만 발송하며 재발송 간격은 60초 |
| `POST /api/auth/email/verify` | `email`, `code`로 회원 로그인. 인증번호는 5분간 유효하며 최대 5회 입력 가능 |
| `GET /api/archive` | 회원 세션으로 관리자 등록 과목(`courses`)과 기존에 폴더에 등록한 자료 목록 조회 |
| `GET /api/archive/files/{id}` | 회원 세션으로 관리자 등록 첨부 파일 열기 |
| `GET /api/archive/download?filename=...` | 회원 세션으로 기존 자료 파일 내려받기 |
| `POST /api/auth/logout` | 세션 종료 |
| `GET /actuator/health` | 애플리케이션 및 DB 상태 확인 |

활동 응답의 `imageUrls`는 표시 순서대로 정렬된 배열입니다. 기존 클라이언트는 요청에 `imageUrl`을 사용해 한 장을 등록할 수 있고, 응답의 `imageUrl`에서 첫 사진을 읽을 수 있습니다.

## 기존 사진 데이터 이전

기존 MySQL에 연결해 서버를 실행하면 Hibernate가 `activity_image` 테이블을 생성합니다. 그다음 같은 데이터베이스에 [사진 이전 SQL](scripts/backfill-activity-images.sql)을 실행하면 기존 `activity.image_url` 값이 첫 번째 사진으로 복사됩니다. 이미 사진 행이 있는 게시물은 건너뜁니다. 이전 전에도 조회 API는 기존 사진을 반환합니다.

`./gradlew test`는 H2의 MySQL 호환 모드로 실행됩니다.

## 새 프론트와 관리자 페이지 실행

1. 기존 MySQL의 `DB_USERNAME`, `DB_PASSWORD`와 최초 관리자용 `ADMIN_EMAIL`, `ADMIN_PASSWORD`를 서버 환경 변수에 설정해 Spring Boot를 실행합니다. 최초 실행에서 관리자 비밀번호는 BCrypt 해시로 MySQL에 저장됩니다. MySQL에 관리자 계정이 하나라도 있으면 초기화 설정으로 계정을 더 만들거나 비밀번호를 변경하지 않습니다. 초기화가 끝나면 관리자 초기화 환경 변수를 제거해도 로그인할 수 있습니다.
2. 같은 컴퓨터라면 `cd frontend` 후 `node server.mjs`를 실행합니다. 별도 컴퓨터라면 `CLUBSITE_API_ORIGIN`에 접근 가능한 Spring Boot 주소를 설정합니다. Windows PowerShell에서는 `$env:CLUBSITE_API_ORIGIN = 'http://127.0.0.1:8080'`처럼 설정한 뒤 `node server.mjs`를 실행합니다.
3. `http://127.0.0.1:3000/admin`에서 이메일과 비밀번호로 로그인합니다. 자료실 이메일 인증은 Spring Boot의 SMTP 설정을 사용합니다.

| 요청 | 동작 |
| --- | --- |
| `GET /api/admin/session` | 관리자 로그인 여부를 `loggedIn`으로 반환 |
| `POST /api/admin/session`, `DELETE /api/admin/session` | 이메일·비밀번호 로그인 및 로그아웃 |
| `POST /api/admin/activities` | `title`, `content`, 선택적인 `activityDate`와 `images`를 multipart로 제출. 날짜 생략 시 한국 시간 기준 당일 사용 |
| `PUT /api/admin/activities/{id}` | 같은 multipart 필드에 기존 사진 주소 `retainedImageUrls`를 추가. 날짜 생략 시 기존 날짜 유지 |
| `DELETE /api/admin/activities/{id}` | 게시물과 직접 업로드한 사진 삭제 |

관리자 변경 요청에는 CSRF 헤더가 필요합니다. 수정·삭제 요청은 목록 응답의 `revision`을 큰따옴표로 감싼 `If-Match` 헤더를 보내야 합니다. 버전은 숫자이며 저장할 때마다 증가합니다. 기존 행의 버전 값이 비어 있으면 0부터 시작합니다. 첫 저장 이후 같은 버전으로 요청하면 409를 반환합니다. 새 관리자 화면은 게시물당 최대 8장, 한 장당 최대 8MiB, 한 요청의 새 사진 합계 최대 32MiB를 지원합니다. 이미지 형식은 JPEG, PNG, WebP입니다. 새 사진은 `/activity-photos/{id}`에서 제공하며, 기존 `/api/activity-photos/{id}`도 조회됩니다. 활동 정보와 사진 파일 바이트가 모두 MySQL에 있어서 등록·수정·삭제는 한 트랜잭션에 반영됩니다.

방문자는 프론트와 같은 주소에서 `/api/activities/years`, `/api/activities?year=2026`, `/activity-photos/{id}`, `/actuator/health`를 호출할 수 있습니다. 상태 확인 응답은 서비스와 DB의 상태만 보여주고 DB 접속 정보는 숨깁니다. 공개 배포에서는 `SESSION_COOKIE_SECURE=true`를 사용합니다.

## 기존 MySQL 업데이트

운영 DB를 백업한 뒤, 같은 `DB_URL`로 새 Spring Boot를 실행합니다. 프로젝트의 Hibernate 스키마 업데이트가 `activity.revision`을 추가합니다. 기존 게시글의 ID와 사진은 유지됩니다. 단일 사진 URL이 남아 있는 글을 새 사진 테이블에 복사하려면 [사진 이전 SQL](scripts/backfill-activity-images.sql)을 같은 DB에서 실행합니다. 조회 기능에는 이 복사가 필수는 아닙니다.

## 첨부 프론트의 SQLite 활동 데이터 이전

새 프론트는 목록 조회와 저장을 Spring Boot/MySQL로 전달합니다. 기존 ZIP에 저장된 SQLite 게시물과 사진은 프로젝트 루트에서 다음 명령으로 옮길 수 있습니다.

```bash
python3 backend/scripts/import-frontend-activities.py /path/to/frontend.zip --check
python3 backend/scripts/import-frontend-activities.py /path/to/frontend.zip
```

첫 명령은 원본 ZIP의 게시물과 사진 개수만 확인합니다. 두 번째 명령은 로컬의 Spring Boot(기본 포트 8080)에 관리자 로그인 후 실제 데이터를 보냅니다. 로컬 HTTP 이전에는 `SESSION_COOKIE_SECURE=false` 설정으로 서버를 실행합니다. 이미 이전된 게시물은 SQLite 원본 ID로 확인해 다시 저장하지 않습니다. SQLite에서 삭제된 행과 별도로 코드에 들어 있던 날짜 없는 예시 활동은 이전 대상에서 제외됩니다. 실제 운영 DB에 반영하기 전에는 대상 DB 연결을 확인하세요.
