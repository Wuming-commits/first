# REST API 调试

导入示例：

```powershell
curl.exe -X POST "http://localhost:8080/api/imports" `
  -F "file=@samples/uv_vis_001.csv" `
  -F "instrumentCode=UVVIS-001" `
  -F "sampleCode=S-001" `
  -F "methodName=UV_VIS" `
  -F "operator=tester"
```

生成处理结果：

```powershell
curl.exe -X POST "http://localhost:8080/api/tasks" `
  -H "Content-Type: application/json" `
  -d "{\"fileId\":1,\"methodName\":\"UV_VIS\",\"operator\":\"tester\",\"parameters\":{\"calibrationFactor\":1,\"concentrationLimit\":1,\"roundingScale\":3}}"
```

复核结果：

```powershell
curl.exe -X POST "http://localhost:8080/api/results/1/review" `
  -H "Content-Type: application/json" `
  -d "{\"reviewer\":\"reviewer\",\"decision\":\"approved\",\"comment\":\"复核通过\"}"
```

追溯查询：

```powershell
curl.exe "http://localhost:8080/api/trace/files/1"
curl.exe "http://localhost:8080/api/trace/results/1"
```
