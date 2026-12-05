# 맞춤 코스와 우천 플랜 B 실행

IntelliJ에서 이 폴더의 `build.gradle`을 열고 JDK 21로 설정합니다. 기존 로그인과 DB 연결 설정은 [팀 실행 안내](team-setup.txt)를 따릅니다. 여행 기능에는 아래 환경변수를 추가합니다.

| 환경변수 | 값 |
| --- | --- |
| `GEMINI_API_KEY` | Gemini Developer API 키 |
| `GEMINI_MODEL` | 키에서 사용 가능한 모델 ID. 기본값은 `gemini-3.8-flash` |
| `NAVER_API_HUB_CLIENT_ID` | NAVER API HUB 애플리케이션의 Client ID. 지역 검색과 블로그 검색에 사용 |
| `NAVER_API_HUB_CLIENT_SECRET` | NAVER API HUB Client Secret |
| `NAVER_SEARCH_CLIENT_ID` | 기존 네이버 개발자센터 검색 API Client ID. API HUB 키가 없을 때 블로그 검색에 사용 |
| `NAVER_SEARCH_CLIENT_SECRET` | 기존 네이버 개발자센터 검색 API Client Secret |

블로그 검색은 NAVER API HUB 키를 우선 사용합니다. 기존 네이버 개발자센터 검색 API 키도 블로그 검색에 사용할 수 있지만, 네이버 안내에 따라 2027년 6월 30일 지원 종료 예정입니다. NAVER API HUB 애플리케이션에는 **블로그 검색** API 권한이 선택되어 있어야 합니다.

공유 DB에 `trip`, `trip_member`, `trip_day`, `trip_place`, `place`가 있는지 팀 DB 설정에서 확인합니다. 이 기능은 기존 [스키마](../db/schema.sql)를 사용합니다. Open-Meteo 날씨 조회는 기본 설정에서 별도 키를 사용하지 않습니다.

1. 앱을 실행하고 로그인한 뒤 **내 계정 → 내 여행 → 새 여행 만들기**로 들어갑니다.
2. 여행지는 네이버 주소에 포함되는 지역명으로 입력합니다. 예시는 `부산 해운대구`입니다. 여행 기간은 최대 7일입니다.
3. 일정 생성이 완료되면 각 날짜의 시간, 장소, 주소, 실내·실외 구분과 예상 비용을 확인합니다.
4. 야외 일정이 있는 날의 최대 강수확률이 60% 이상이거나 날씨 조회가 실패하면 **플랜 B 미리보기**를 사용할 수 있습니다. 예보 범위 밖 날짜는 화면에 따로 표시합니다.
5. 변경 내용을 확인하고 적용합니다. **원래 일정으로 되돌리기**로 해당 날짜의 원본을 다시 확인할 수 있습니다.

네이버 검색은 장소명과 주소·좌표를 확인합니다. 실내·실외 구분과 예상 비용은 AI가 제안하는 정보이며, 방문 전 운영시간은 따로 확인해야 합니다.

API 문서: [Gemini](https://ai.google.dev/gemini-api/docs/migrate-to-interactions), [네이버 지역 검색](https://developers.naver.com/docs/serviceapi/search/local/local.md), [Open-Meteo](https://open-meteo.com/en/docs).

