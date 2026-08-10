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
$env:LAB_RECORD_JWT_SECRET="至少32字节的随机密钥"
$env:LAB_RECORD_JWT_EXPIRATION_MS="86400000"
```

启动后会自动初始化：

- 用户：`tester`（测试人员）、`reviewer`（复核人员）、`admin`（系统管理员），初始密码与用户名相同。
- 仪器：`UVVIS-001`
- 样品：`S-001`、`S-002`、`S-003`
- 模板：`UVVIS_DEFAULT` v1（内容驱动计算：空白校正、系数换算、结果修约、异常判断）

如果本机暂时没有可用的 MySQL 凭据，可以用 H2 文件库跑通接口联调：

```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

业务数据库仍以 MySQL 为默认配置，`local` 仅用于初期调试。

## 鉴权

- `POST /api/login`：`{ "username": "...", "password": "..." }` → 返回 JWT 与用户信息。
- 其余接口均需在请求头携带 `Authorization: Bearer <token>`。
- 角色权限：结果复核需 `REVIEWER` / `ADMIN`；模板版本创建需 `ADMIN`；操作人统一以登录用户为准。

核心接口：

- `POST /api/login`
- `GET /api/health`
- `GET /api/instruments`
- `GET /api/samples`
- `GET /api/users`
- `GET /api/templates`
- `POST /api/imports`
- `POST /api/tasks`
- `POST /api/results/{resultId}/review`（需 REVIEWER / ADMIN）
- `POST /api/templates/{templateId}/versions`（需 ADMIN）
- `GET /api/trace/files/{fileId}`
- `GET /api/trace/results/{resultId}`

运行测试：

```powershell
cd backend
mvn test
```
