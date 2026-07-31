# 后端调试说明

Spring Boot 后端位于 `backend/`，默认连接本机 MySQL：

```powershell
docker compose up -d mysql
cd backend
mvn spring-boot:run
```

本工程已在 `backend/.mvn/maven.config` 中把 Maven 本地仓库固定到 `../data/m2`，避免写入系统 Maven 目录。

可用环境变量：

```powershell
$env:LAB_RECORD_DB_URL="jdbc:mysql://localhost:3306/lab_records?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
$env:LAB_RECORD_DB_USER="lab_user"
$env:LAB_RECORD_DB_PASSWORD="lab_password"
$env:LAB_RECORD_STORAGE_DIR="..\storage\backend"
```

启动后会自动初始化：

- 用户：`tester`、`reviewer`、`admin`
- 仪器：`UVVIS-001`
- 样品：`S-001`、`S-002`、`S-003`
- 模板：`UVVIS_DEFAULT` v1

如果本机暂时没有可用的 MySQL 凭据，可以用 H2 文件库跑通接口联调：

```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

业务数据库仍以 MySQL 为默认配置，`local` 仅用于初期调试。

核心接口：

- `GET /api/health`
- `GET /api/instruments`
- `GET /api/samples`
- `GET /api/templates`
- `POST /api/imports`
- `POST /api/tasks`
- `POST /api/results/{resultId}/review`
- `GET /api/trace/files/{fileId}`
- `GET /api/trace/results/{resultId}`

运行测试：

```powershell
cd backend
mvn test
```
