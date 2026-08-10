# ICP-OES（Sr/Si）原始数据解析与实验报告生成 — 增量 PRD

> **文档性质**：增量 PRD（聚焦变更点）。不改动既有 UV_VIS 链路，新增 ICP-OES（Sr/Si）能力。
> **版本**：v1.0（初稿，待复核）　**作者**：许清楚（Product Manager）　**日期**：2025-08-06

---

## 0. 背景与现状约束（变更边界）

| 维度 | 现状（已读代码确认） | 对本次变更的含义 |
|---|---|---|
| 模板引擎 | `TemplateProcessor`（JEXL3，逐行处理）支持 formulas/parameters/steps/unitConversions/abnormalExpression；**不支持跨行聚合**、**不支持输出非数值字符串（如 `<检出限`）** | ICP 空白均值/平行样均值/加标回收率/检出限格式化**不能在模板引擎内做**，必须放在独立的「报告构建器」 |
| 处理入口 | `ProcessingService.process(ProcessRequest)` 为**单文件**入口（`fileId`→单模板版本→结果） | ICP 多文件（1 CSV + 2 PDF）需新增分支/独立端点 |
| 参考数据源 | `ReferenceDataService`/`ReferenceDataController` 当前**仅 GET**；**未引入 pdfbox** | 需新增 PDF 上传+表格解析路径与依赖 |
| 解析器 | `ParserRegistry` 按 `parserKey` 注册；现有 CSV/Excel/TXT | 新增 `icp_csv` 解析器，互不干扰 |
| 前端 | `ImportView` 单文件上传；`ReferenceView` 仅展示清单 | 新增 ICP 导入页、ICP 报告视图；参考页加 PDF 上传 |
| **用户硬约束** | PDF **仅读取表格数据**（直线图不读），用于推导检出限 | PDF 解析只提取表格文本，忽略图形 |

---

## 1. 产品目标（一句话）

在既有电子记录系统上增量接入 ICP-OES（Sr/Si）原始数据解析与《原始记录表》自动生成，使上传员一次导入即产出复核可用的检测值/计算值/报告值及标准点核查、平行样均值、加标回收率，并在 PDF 不可解析时回退到模板默认检出限以保证流程可用。

---

## 2. 用户故事

- **上传员**：我希望在一次操作中同时选择 1 个 ICP CSV 与 2 个液相标准差 PDF 完成导入与解析预览，这样我无需多次上传、也无需手工汇总空白与检出限。
- **复核员**：我希望在系统内查看由数据自动生成的报告（检测值/计算值/报告值、平行样均值、标准点核查、加标回收率）并一键发起复核留痕，这样我可以快速核对仪器曲线与标准点是否达标。
- **报告查看员**：我希望在系统内查看报告并导出与 W26033 版式一致的 xlsx，这样我可以直接归档/上报，不必手工誊抄。

---

## 3. 核心算法规则（已反推，写死默认值 + 模板可覆盖）

- **空白校正**：`ρ = (ρ1 − ρ0)·f`，本批空白≈0，计算值≈检测值修约。空白选取规则见 §6（默认 BLK1/BLK2/BLK+ 均值）。
- **检出限**：Sr `< 0.04`、Si `< 0.52`（默认值，可由 PDF 提取覆盖）；低于检出限显示 `<0.04` / `<0.52`。
- **修约**：Sr 保留 2 位小数、Si 保留 1 位小数。
- **平行样均值**：同 Sample ID 的「…平行样」取均值填入平行样均值表。
- **标准点核查**：STD-5 实测 vs 认证值（Sr 1.0 / Si 10.0），相对偏差要求 ≤10%（5%/3% 含义见 §6）。
- **加标回收率**：如 W2603301+（锶 108% / 硅 101%），加标量 Sr 1.0 / Si 10.0。
- **工作曲线与校准方程**：来自仪器，不在 CSV；作为模板 metadata 录入（P2 由 TemplateView 维护）。

---

## 4. 需求池（按优先级）

### P0（Must have）

1. **ICP CSV 解析器（parserKey = `icp_csv`）**
   - 新增 `IcpCsvInstrumentFileParser implements InstrumentFileParser`，由 `ParserRegistry` 自动注册。
   - 解析列 `Sample ID, Line, View, Conc., Units, Date Sample`；每行一元素：Si 251.611 r / Sr 407.771 r；Conc. 单位 mg/L。
   - 归一化 `ParsedRow` 字段：`sampleId, sampleType(blank/standard/sample/parallel/spike，由 Sample ID 规则识别), element(Sr/Si), wavelength, concentration, unit, dateSample`。
   - `supports("icp_csv", filename, contentType)` 仅匹配 `.csv`；与现有 CSV 解析器以 parserKey 区分，互不干扰。

2. **PDF 液相标准差解析（仅表格）**
   - `pom.xml` 新增 `pdfbox` 依赖。
   - 新增 `ReferenceDataPdfParser`：用 pdfbox 提取 PDF **表格文本**（忽略直线图），输出每元素液相标准差(SD)；按 `k×SD`（默认 k=3，见 §6）得检出限。
   - 解析失败（图片型 PDF / 无表格文字）→ 返回 `null`，触发回退。

3. **ICP 报告构建器（跨行聚合 + 检出限格式化）**
   - 新增 `IcpReportService`（或 `ProcessingService` 内 ICP 分支），输入：CSV 的 ParsedRecords + 检出限来源（PDF 提取或回退参数）+ 模板 metadata。
   - 完成：空白校正（跨行均值 ρ0）、逐样品计算值 `ρ=(ρ1−ρ0)·f`、检测值/计算值/报告值、**低于检出限格式化为 `<DL` 字符串**、平行样均值、标准点核查（STD-5/STD-2 实测 vs 认证、相对偏差）、加标回收率。
   - 输出 `ProcessingResult.resultJson`（报告型结构见 §7），复用 `AuditService` 留痕。
   - **约束**：跨行聚合与 `<检出限` 字符串**不得**在 `TemplateProcessor` 内实现（其逐行/数值约束）；`TemplateProcessor` 仅可用于逐行基础运算，最终聚合/格式化在报告构建器。

4. **处理服务分支对接（多文件 + 参考源）**
   - 新增 `IcpProcessRequest(csvFileId, pdfFileIds[2], parameters)` 与端点 `POST /api/process/icp`（推荐独立端点，避免污染现有单文件链路；不改动 `ProcessRequest`）。
   - 流程：导入 CSV → `icp_csv` 解析 → 上传 2 PDF 至参考源 → 解析提取检出限（失败回退）→ `IcpReportService` 构建 → 存 `ProcessingResult(status=PENDING_REVIEW)` → 审计。

5. **DataInitializer 播种 ICP 仪器 + 模板**
   - 仪器：`ICP-OES-001`（name 如「ICP-OES 等离子体发射光谱仪 001」，instrumentType=`ICP_OES`，parserKey=`icp_csv`）。
   - 模板：`methodName=ICP_OES`，`templateCode=ICP_OES_SRSI`；`TemplateVersion.contentJson` 含：`elements=[Sr,Si]`、per-element `roundingScale`(2/1)、per-element `defaultDetectionLimit`(0.04/0.52)、`calibration` 占位 metadata（workCurve/calibrationEquation，P2 维护）。
   - 在现有 `run()` 末尾追加，不改动 UV_VIS 既有播种。

6. **xlsx 导出端点**
   - 新增 `GET /api/icp/report/{resultId}/export`，用 poi-ooxml（已具备）生成与 W26033《原始记录表》版式一致的 xlsx（多 sheet：样品检测/计算/报告值、平行样均值、标准点核查、加标回收率）；工作曲线/校准方程写入表头/备注（来自模板 metadata）。

### P1（Should have）

7. **前端 ICP 导入页（多文件）** — 新路由 `icp-import` + `IcpImportView.vue`；仪器选择默认锁定 `ICP-OES-001`；多文件上传区（1 CSV + 2 PDF）；上传后显示解析预览（样品数、元素、空白、检出限来源 PDF/回退）。

8. **前端 ICP 报告视图** — 新路由 `icp-report` + `IcpReportView.vue`；分表展示：样品检测值/计算值/报告值、平行样均值、标准点核查、加标回收率；超标标红。

9. **导出按钮** — 报告视图内「导出 xlsx」按钮调用 P0 端点。

### P2（Nice to have）

10. **多元素/多波长扩展点** — 模板 `contentJson` 以 `elements[]`（含 wavelength、roundingScale、detectionLimit）数组驱动，新增元素/波长无需改代码；解析器按 `View` 列动态映射 element/wavelength。

11. **模板视图维护工作曲线/校准方程** — `TemplateView.vue` 支持编辑 ICP 模板的 `workCurve`/`calibrationEquation` metadata 并生成新 `TemplateVersion`（changeNote 留痕）。

---

## 5. UI 设计稿（文字描述）

### 5.1 ICP 导入页（icp-import）
- 顶部：仪器选择下拉（默认 = `ICP-OES-001`，锁定或可选）。
- 中部：多文件上传区，三段槽位：① 测量 CSV（必填）② 液相标准差 PDF-Si（选填，可回退）③ 液相标准差 PDF-Sr（选填，可回退）。
- 底部：解析预览卡片——样品总数、元素列表、空白均值、检出限来源（PDF 提取值 / 模板默认回退）、解析错误提示（若 PDF 不可解析）。
- 操作：「生成报告」按钮 → 调 `POST /api/process/icp`。

### 5.2 ICP 报告视图（icp-report）
- 表1「样品检测值/计算值/报告值」：列 = Sample ID、类型、Sr 检测值、Sr 计算值、Sr 报告值（`<DL` 格式化）、Si 检测值/计算值/报告值（同上）。
- 表2「平行样均值」：同样品平行样均值行。
- 表3「标准点核查」：STD-5/STD-2 实测 vs 认证、相对偏差、是否 ≤10%（超标标红）。
- 表4「加标回收率」：加标样、加标量、回收率%、是否合格。
- 右上：「导出 xlsx」按钮。

### 5.3 参考数据源页（reference）
- 新增「上传液相标准差 PDF」区；上传后显示提取的每元素液相标准差(SD)与推导检出限（k×SD），解析失败提示「已回退至模板默认检出限」。

---

## 6. 待确认问题（及建议默认处理）

1. **PDF 图片型不可提取文字** → 默认回退模板参数（Sr=0.04/Si=0.52），UI 标注「回退」。
2. **空白具体选取规则** → 默认取 BLK1/BLK2/BLK+ 均值作 ρ0；若仅一个空白则用该值。
3. **工作曲线/校准方程录入方式** → P2 由 TemplateView 录入；P0 以模板 metadata 占位字段先行，报告表头展示。
4. **检出限倍数 k** → 默认 3×SD；若方法规定其他倍数（3σ/2σ）待确认。
5. **STD-5 相对偏差「5%/3%」含义** → 建议默认以 ≤10% 为合格判据，5%/3% 疑为 Sr/Si 方法允差，待用户确证。
6. **STD-2 是否纳入核查 / 加标量** → 默认 STD-2 仅作第二标准点核查；加标量 Sr 1.0 / Si 10.0 取 W26033 实测。
7. **稀释倍数 f 来源** → 默认 f=1（本批未稀释）；若样品有稀释需导入时录入，待确认。
8. **报告结果落库与复核链路** → 默认复用既有 `ProcessingResult(PENDING_REVIEW)`→`ReviewRecord` 链路，ICP 报告作为 resultJson 的一种结构，复核员在通用 `ReviewView` 复核（或 ICP 专用入口待定）。

---

## 7. 数据契约（关键 resultJson 结构，草案）

```json
{
  "method": "ICP_OES",
  "instrument": "ICP-OES-001",
  "detectionLimitSource": "PDF | TEMPLATE_FALLBACK",
  "detectionLimit": { "Sr": 0.04, "Si": 0.52 },
  "blank": { "Sr": 0.0, "Si": 0.0 },
  "samples": [
    { "sampleId": "W2600701", "type": "sample",
      "Sr": { "measured": 0.12, "calculated": 0.12, "reported": "0.12" },
      "Si": { "measured": 3.4, "calculated": 3.4, "reported": "3.4" } }
  ],
  "parallelMeans": [ "..." ],
  "stdChecks": [
    { "std": "STD-5", "element": "Sr", "measured": 1.05, "certified": 1.0, "relDev": 0.05, "pass": true }
  ],
  "spikes": [
    { "sampleId": "W2603301+", "element": "Sr", "spiked": 1.0, "recovery": 1.08, "pass": true }
  ],
  "metadata": { "workCurve": "...", "calibrationEquation": "...", "k": 3 }
}
```

---

## 8. 验收标准（要点）

- P0-1：导入 ICP CSV，ParsedRecord 正确拆分 element/sampleType/wavelength。
- P0-3：空白≈0 时计算值≈检测值修约；低于检出限输出字符串 `<0.04`/`<0.52`；平行样均值、标准点核查、加标回收率计算正确。
- P0-4：2 PDF 缺其一/全缺 → 回退模板检出限且流程不中断。
- P0-5：重启后 `ICP-OES-001` 与 `ICP_OES_SRSI` 模板存在。
- P0-6：导出 xlsx 版式与 W26033 一致、可打开。
- P1-7/8/9：前端完成「导入→报告→导出」闭环。

---

## 9. 风险与依赖

- pdfbox 引入与 PDF 表格提取稳定性（图片型 PDF 回退必须可用）。
- 跨行聚合逻辑与 `TemplateProcessor` 职责边界需架构评审（见 P0-3 约束）。
- 既有 UV_VIS 链路零改动；新能力经 `parserKey`/`methodName`/路由隔离。
