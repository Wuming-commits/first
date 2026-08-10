# 实验测试仪器电子记录系统初版

本仓库按“需求调研 - 架构设计 - 解析开发 - 模板处理 - 记录追溯 - 测试部署”的技术路线，补充一套可调试的 B/S 架构项目：

- `backend/`：Spring Boot 后端，提供导入、解析、模板、处理、复核、追溯 REST API，并基于 JWT 实现登录与角色权限控制。
- `frontend/`：Vue 3 前端工作台（含登录与多模块：数据导入、处理模板、结果复核、记录追溯、基础数据）。
- `docker-compose.yml`：MySQL 8.4 + 后端 + 前端（nginx）一键编排。
- `docs/`：架构与 API 调试说明。

## 鉴权与角色权限

系统现已实现基于角色的权限控制（RBAC），所有写操作与复核需先登录：

- 调试账号（初始密码与用户名相同）：`tester`（测试人员）、`reviewer`（复核人员）、`admin`（系统管理员）。
- 数据导入 / 处理结果生成：任意已登录用户。
- 结果复核（通过 / 退回）：`reviewer`、`admin`。
- 处理模板版本创建：`admin`。
- 操作人（operator / reviewer）一律以登录用户为准，前端不可伪造。

> 生产环境务必通过环境变量 `LAB_RECORD_JWT_SECRET` 设置至少 32 字节的随机密钥。

## 快速启动（本地开发）

启动 MySQL：

```powershell
docker compose up -d mysql
```

启动后端：

```powershell
cd backend
mvn spring-boot:run
```

后端 Maven 依赖会自动缓存到 `data/m2`。

没有 MySQL 凭据时，可先用本地 H2 调试 profile：

```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

启动前端：

```powershell
cd frontend
npm install
npm run dev
```

访问：

- 前端：`http://localhost:5173`（先到 `/login` 登录）
- 后端健康检查：`http://localhost:8080/api/health`

## 一键部署（容器）

```powershell
docker compose up -d --build
```

- 前端：`http://localhost:8088`
- 后端：`http://localhost:8080/api/health`

## 调试流程

1. 在 `/login` 以 `tester` 登录，选择默认仪器 `UVVIS-001` 和样品 `S-001`。
2. 上传 `samples/uv_vis_001.csv`。
3. 查看解析数据和字段校验结果。
4. 设置模板参数并生成处理结果。
5. 以 `reviewer` 登录，在“结果复核”中通过或退回。
6. 在“记录追溯”中查看文件正向追溯或结果反向追溯。

## 后端能力

- MySQL 保存用户、仪器、样品、原始文件、解析数据、模板版本、处理任务、处理结果、复核记录和审计日志。
- 原始文件集中存储，数据库记录路径和 SHA-256 摘要。
- CSV、TXT、Excel 解析器通过统一接口注册（插件化）。
- 处理模板以版本形式保存，模板内容驱动计算（字段筛选、单位换算、空白校正、公式计算、结果修约、异常判断），处理任务固定引用模板版本与运行参数。
- 原始数据、中间解析数据和最终结果分开保存。
- 追溯接口支持从文件正向追溯任务与结果，也支持从结果反向追溯原始文件、解析记录、模板版本和复核记录。

## 更多说明

- 架构说明：[docs/architecture.md](docs/architecture.md)
- API 调试：[docs/api.md](docs/api.md)
- 后端说明：[backend/README.md](backend/README.md)
- 前端说明：[frontend/README.md](frontend/README.md)
