# Art-Sync 빌드 오류 및 로그인 유지 정리

## 추가된 기능

### 로그인 90일 유지

로그인 세션과 브라우저 쿠키 유지 시간을 90일로 설정했다.

위치:

```text
src/main/resources/application.yml
```

설정:

```yml
server:
  servlet:
    session:
      timeout: 90d
      cookie:
        max-age: 90d
```

의미:

- 로그인 후 세션 만료 시간이 90일로 늘어난다.
- 브라우저에 저장되는 `JSESSIONID` 쿠키도 90일 동안 유지된다.
- 로그아웃하면 즉시 세션이 삭제된다.
- 서버가 세션을 메모리에만 저장하는 경우, 서버 재시작 시 로그인은 풀릴 수 있다.

## build가 실패했던 이유

### 1. 처음 build 실패 원인

처음 `clean build`가 실패했던 직접 원인은 `compileTestJava` 단계였다.

흐름은 다음과 같았다.

```text
compileJava 성공
bootJar 성공
jar 생성 성공
compileTestJava 실패
```

즉, 실행용 JAR 생성 자체가 실패한 것은 아니었다.  
테스트 코드를 컴파일하는 단계에서 메인 클래스들을 못 찾는 문제가 발생했다.

대표 에러:

```text
package com.artsync.common.exception does not exist
cannot find symbol: BusinessException
cannot find symbol: TimeSlot
cannot find symbol: ReservationRepository
cannot find symbol: TimeSlotService
```

정리:

```text
clean 실패 X
JAR 생성 실패 X
테스트 컴파일 실패 O
```

배포용 JAR만 필요하면 아래 명령으로 만들 수 있다.

```powershell
.\gradlew.bat clean bootJar
```

테스트를 제외하고 build를 돌리려면 아래 명령을 사용할 수 있다.

```powershell
.\gradlew.bat clean build -x test
```

## clean이 실패했던 이유

나중에 `clean`이 실패한 원인은 Gradle이 만든 문제 보고서 파일이었다.

문제 파일:

```text
build/reports/problems/problems-report.html
```

에러 내용:

```text
Unable to delete directory 'build'
Failed to delete some children
build/reports/problems/problems-report.html
```

즉, 앱 코드 오류가 아니라 Gradle 보고서 파일이 잠기거나 권한 문제로 삭제되지 않아서 `clean`이 실패했다.

## 적용한 해결

### Gradle problems report 비활성화

위치:

```text
gradle.properties
```

설정:

```properties
org.gradle.problems.report=false
```

이 설정은 Gradle의 HTML 문제 보고서 생성을 끈다.

### clean 작업 보강

위치:

```text
build.gradle
```

설정:

```gradle
tasks.named('clean') {
    setDelete(fileTree(layout.buildDirectory) {
        exclude 'reports/problems/**'
    })
}
```

의미:

- 기존에 잠긴 `build/reports/problems` 파일이 남아 있어도 `clean`이 거기서 멈추지 않게 한다.
- 앱 빌드에 필요한 나머지 산출물은 정상적으로 정리된다.

## 현재 확인된 상태

아래 명령은 성공 확인됨.

```powershell
.\gradlew.bat clean build
```

결과:

```text
BUILD SUCCESSFUL
```

테스트까지 포함해서 성공 확인했다.

## 배포할 JAR

배포할 파일:

```text
build/libs/art-sync-0.0.1-SNAPSHOT.jar
```

주의:

```text
art-sync-0.0.1-SNAPSHOT-plain.jar
```

위 파일은 일반 plain JAR이므로 Spring Boot 실행 배포용으로는 보통 사용하지 않는다.

## 실패 시 정리 기준

앞으로 `clean` 또는 `build`가 실패하면 아래 기준으로 보면 된다.

```text
1. 어떤 명령이 실패했는지
2. 어느 단계에서 실패했는지
3. 진짜 원인이 코드인지, 테스트인지, Gradle 파일 잠금인지
4. JAR 생성에는 영향이 있는지
5. 바로 사용할 수 있는 해결 명령
6. 수정이 필요한 파일이 있는지
```

예시:

```text
실패 명령: .\gradlew.bat clean build
실패 단계: compileTestJava
원인: 테스트 코드 컴파일 실패
JAR 생성 여부: bootJar는 성공, 배포용 JAR은 생성됨
해결: 테스트 수정 또는 .\gradlew.bat clean build -x test 사용
```
