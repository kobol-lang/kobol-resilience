# kobol-resilience

Vendor-neutral resilience contracts and implementation adapters for Kobol.

| Module | JVM floor | Responsibility |
|---|---:|---|
| `kobol-resilience-core` | Java 8 | Retry, timeout, circuit breaker, and bulkhead ports |
| `kobol-resilience4j` | Java 17 | Resilience4j implementation |

## Build

```powershell
.\gradlew.bat clean build verifyBytecode --console=plain
```

## Maven Central

Published coordinates use `org.kobol-lang.resilience`.
Release tags publish through `.github/workflows/publish-central.yml`.
