# 前端调试说明

Vue 3 前端位于 `frontend/`：

```powershell
cd frontend
npm install
npm run dev
```

默认开发地址为 `http://localhost:5173`，Vite 会把 `/api` 代理到 `http://localhost:8080`。

## 路由与模块

应用使用 `vue-router`，登录后进入工作台：

- `/import` 数据导入：上传原始文件、查看解析数据、生成处理结果。
- `/templates` 处理模板：查看模板版本与内容（管理员可新建版本）。
- `/review` 结果复核：对待复核结果通过 / 退回（需 REVIEWER / ADMIN）。
- `/trace` 记录追溯：文件正向追溯与结果反向追溯。
- `/reference` 基础数据：仪器、样品、用户。

未登录访问受保护路由会自动跳转到 `/login`；登录态失效（401）会自动退出并回到登录页。

调试账号（初始密码与用户名相同）：`tester`、`reviewer`、`admin`。

构建生产包：

```powershell
npm run build
```

生产构建产物在 `dist/`，可由 `nginx` 托管，并将 `/api` 反向代理到后端（见 `nginx.conf` 与 `docker-compose.yml`）。

如需改后端地址：

```powershell
$env:VITE_API_BASE_URL="http://localhost:8080/api"
npm run dev
```
