# 지역 팩 쓰는 법

지역 하나를 직접 정리한 내용은 폴더 하나입니다. **폴더를 더하면 코드를 고치지 않아도** 그 지역 화면이 채워집니다.

```
app/src/main/assets/regions/<지역 키>/
  pack.json
  photos/*.jpg     캘린더·MY 에 쓰는 사진
  frames/*.webp    포토 프레임 그림
```

지역 키는 관광공사 법정동 코드 `시도-시군구`(정읍 = `52-180`)이고, 폴더 이름과 `pack.json` 의 `key` 가 같아야 합니다.
정읍 팩(`52-180`)을 복사해서 고치는 것이 가장 빠릅니다.

## pack.json

| 항목 | 내용 | 없으면 |
|---|---|---|
| `key` `name` `addresses` | 키, 짧은 이름("정읍"), 주소에 나오는 시군구 이름("정읍시") | 필수 |
| `cover` | 목록을 받기 전에 보여 줄 대표 장면 (`title`, `photo`) | 자리표시 그림 |
| `touristInfo` | 관광안내소 `name`, `phone` | 전국 공통 1330 |
| `spots` | 이름에 `match` 가 든 장소의 방위·좋은 시간·구도·머무는 시간·설명 | 관광공사 분류로 추정 |
| `stories` `reflectPlaces` `waterPlaces` | 지도의 이야기, 반영을 담는 곳, 물가 | 이름과 분류로 판단 |
| `highlights` | 절정 시기. `from`/`to` 는 `MM-DD` | 날짜 없이 계절에 어울리는 곳만 |
| `missions` | 지역 미션. `replaces` 는 대신할 공통 미션의 id | 공통 미션 8개 |
| `frames` `palettes` | 프레임, 색감. 색은 `#RRGGBB` | 공통 테마만 |

- 그림 경로는 그 팩 폴더 기준입니다.
- `spots` 는 앞에 있는 것이 우선입니다. 구체적인 이름을 위에 둡니다.
- `frames`·`missions` 의 `id` 는 모든 팩을 통틀어 겹치면 안 됩니다. 저장된 기록이 이 이름으로 이어지므로, 한 번 내보낸 id 는 바꾸지 않습니다.
- 프레임 `single` 은 `windows` 1개, `fourCut` 은 4개입니다.
- 확인하지 않은 절정 날짜는 넣지 않습니다. 비워 두면 앱이 날짜를 말하지 않습니다.

형식·그림 파일·id 중복은 `RegionPackTest` 가 모든 폴더를 돌며 검사합니다.

```
gradlew.bat :app:testDebugUnitTest
```
