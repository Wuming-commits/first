# 前端调试说明

Vue 3 前端位于 `frontend/`：

```powershell
cd frontend
npm install
npm run dev
```

默认开发地址为 `http://localhost:5173`，Vite 会把 `/api` 代理到 `http://localhost:8080`。

如需改后端地址：

```powershell
$env:VITE_API_BASE_URL="http://localhost:8080/api"
npm run dev
```
