# 实验测试仪器电子记录系统初版

本仓库已按“需求调研 - 架构设计 - 解析开发 - 模板处理 - 记录追溯 - 测试部署”的技术路线，补充一套可调试的 B/S 架构项目：

- `backend/`：Spring Boot 后端，提供导入、解析、模板、处理、复核、追溯 REST API。
- `frontend/`：Vue 3 前端工作台，提供上传、任务配置、结果复核和追溯查看。
- `docker-compose.yml`：MySQL 8.4 调试数据库。
- `docs/`：架构与 API 调试说明。

## 快速启动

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

- 前端：`http://localhost:5173`
- 后端健康检查：`http://localhost:8080/api/health`

## 调试流程

1. 在前端选择默认仪器 `UVVIS-001` 和样品 `S-001`。
2. 上传 `samples/uv_vis_001.csv`。
3. 查看解析数据和字段校验结果。
4. 设置模板参数并生成处理结果。
5. 以 `reviewer` 复核通过或退回。
6. 查看文件追溯或结果追溯。

## 后端能力

- MySQL 保存用户、仪器、样品、原始文件、解析数据、模板版本、处理任务、处理结果、复核记录和审计日志。
- 原始文件集中存储，数据库记录路径和 SHA-256 摘要。
- CSV、TXT、Excel 解析器通过统一接口注册。
- 处理模板保留版本号，处理任务固定引用模板版本与运行参数。
- 原始数据、中间解析数据和最终结果分开保存。
- 追溯接口支持从文件正向追溯任务与结果，也支持从结果反向追溯原始文件、解析记录、模板版本和复核记录。

## 更多说明

- 架构说明：[docs/architecture.md](docs/architecture.md)
- API 调试：[docs/api.md](docs/api.md)
- 后端说明：[backend/README.md](backend/README.md)
- 前端说明：[frontend/README.md](frontend/README.md)
