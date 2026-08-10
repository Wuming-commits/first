# ICP-OES（Sr/Si）原始数据解析与《原始记录表》自动生成 —— 增量设计

> **作者**：高见远（Architect）　**日期**：2025-08-06　**性质**：增量设计（只读核对真实源码，未修改任何文件）
> **配套 PRD**：`docs/ICP_Sr_Si_增量PRD.md`　**配套图**：`docs/ICP_class_diagram.mermaid`、`docs/ICP_sequence_diagram.mermaid`

---

## 0. 设计边界与已核对事实（基于真实源码）

| 事实（已读代码确认） | 对本次设计的影响 |
|---|---|
| `InstrumentFileParser` 接口仅 `supports(parserKey, filename, contentType)` + `parse(Path, ParseContext)`；`ParserRegistry.resolve` 用 `parsers.stream().filter(supports).findFirst()`，解析器列表由 Spring 按 `Ordered`/`@Order` 排序注入 | **关键风险**：`CsvInstrumentFileParser.supports` 对**任意 `.csv` 文件**返回 true（按扩展名）。若新增 `IcpCsvInstrumentFileParser` 也按 `parserKey=="icp_csv"` 匹配，导入 ICP 的 CSV 时两者会同时命中，`findFirst` 顺序不确定 → 歧义。 |
| UV_VIS 仪器 `UVVIS-001` 的 `parserKey="auto_table"`，实际靠 `CsvInstrumentFileParser` 的扩展名匹配完成解析（`auto_table` 无对应按 key 的解析器） | ICP 不能破坏此链路。 |
| `TemplateProcessor`（JEXL3）逐行处理，输出 `rows`（`List<Map>`），无跨行聚合、不支持非数值字符串 | 跨行聚合与 `<检出限` 字符串**必须**放在 `IcpReportService`，不得进模板引擎（硬约束）。 |
| `ProcessingService.process(ProcessRequest)` 为单文件入口：`fileId → templateVersion → 存 ProcessingTask + ProcessingResult(PENDING_REVIEW) → 审计` | ICP 多文件（1 CSV + 2 PDF）需**独立分支/独立端点**，不改 `ProcessRequest`、不改 `ProcessingService.process`。 |
| `ReferenceDataController` 仅 GET；`ReferenceDataService` 只提供 instruments/samples/users；无 `ReferenceData` 实体/仓库 | 需新增 PDF 上传+解析路径（补 GET-only 缺口），新增解析器与（可选）实体。 |
| `DataInitializer.run()` 末尾播种 `UVVIS-001` + `UVVIS_DEFAULT` 模板，**不改动**既可 | ICP 仪器/模板在 `run()` 末尾追加 `orElseGet` 块。 |
| `pom.xml`：已有 `poi-ooxml 5.3.0`、`commons-csv 1.11.0`、`commons-jexl3 3.3`；**无 pdfbox** | 新增 `pdfbox` 依赖。 |
| `ProcessingResult`(task, versionNo, resultJson, status, createdBy) + `ReviewRecord`(result, reviewer, decision, comment) + `ReviewController`(`POST /api/results/{id}/review`) + `AuditService.record(...)` | ICP 报告直接落 `ProcessingResult.resultJson`，复用既有复核/审计链路，**零改动**复核侧。 |

**解析器歧义的最终修复方案（零改动既有代码）**：`IcpCsvInstrumentFileParser` 实现 `InstrumentFileParser` **且**实现 `Ordered`（返回 `Ordered.HIGHEST_PRECEDENCE`），`supports` 仅当 `parserKey.equals("icp_csv")` 为 true。因 Spring 注入 `List<InstrumentFileParser>` 时按 `Ordered` 排序，该解析器排在最前；`resolve("icp_csv","W26007….csv",…)` 时 `findFirst` 直接命中它，`CsvInstrumentFileParser` 不会被触及。对 `auto_table`（UV_VIS）调用时 `IcpCsv.supports("auto_table",…)` 为 false，链路不受影响。→ **不修改 `InstrumentFileParser`、`ParserRegistry`、`CsvInstrumentFileParser`**。

---

## 1. 实现方案与框架选型

- **技术栈不变**：Spring Boot 3.3.5 + Java 17（后端）、Vue 3 + vue-router + Pinia-free(`reactive`) + lucide-vue-next（前端）。
- **新增依赖**：`org.apache.pdfbox:pdfbox:3.0.3`（稳定 3.x；详见 §6）。
- **PDF 表格解析策略**：使用 `PDFTextStripper` 提取**纯文本**（不引入 OCR）。ICP 液相标准差 PDF 的表格为文字，直线图为**矢量图形、无文本**，因此 `getText()` 天然只读到表格、忽略直线图，符合用户硬约束。图片型（扫描）PDF 提取不到有效数字 → 解析器返回 `null` → 触发模板默认检出限回退。
- **xlsx 导出**：复用既有 `poi-ooxml 5.3.0`，新增 `IcpReportExcelExporter`。
- **能力隔离**：所有新能力经 `parserKey="icp_csv"`（解析器）、`methodName="ICP_OES"`（模板/处理）、`/api/icp/**`（路由）隔离；既有 UV_VIS 链路代码**零改动**。
- **跨行聚合与格式化**：全部在 `IcpReportService` 完成；`TemplateProcessor` 仍只承担其既有的逐行数值运算（本次不调用）。

---

## 2. 文件列表及相对路径

### 2.1 新建文件（后端）

| 路径 | 职责 |
|---|---|
| `backend/src/main/java/com/example/labrecords/parser/IcpCsvInstrumentFileParser.java` | 实现 `InstrumentFileParser` + `Ordered`。`supports` 仅匹配 `parserKey=="icp_csv"`；`parse` 读 ICP CSV，按列 `Sample ID/Line/View/Conc.(mg/L)/Units/Date Sample` 归一化为 `ParsedRow`（字段 `sampleId/sampleType/element/wavelength/concentration/unit/dateSample`），含 Sample ID → sampleType 识别与 View → 元素/波长解析。 |
| `backend/src/main/java/com/example/labrecords/parser/ReferenceDataPdfParser.java` | 用 pdfbox 提取 PDF 表格文本 → 每元素液相标准差(SD)；忽略图；解析失败/无数字返回 `null`。输出 `LiquidStdResult(elementSd:Map, k, sourceFileName, fallback:false)`。 |
| `backend/src/main/java/com/example/labrecords/service/IcpReportService.java` | **核心跨行聚合与格式化**：空白均值 ρ0、计算值 ρ=(ρ1−ρ0)·f、检测/计算/报告值、`<检出限` 字符串、平行样均值、STD-5/STD-2 标准点核查、加标回收率。输出报告 `Map`（PRD §7 结构）。 |
| `backend/src/main/java/com/example/labrecords/service/IcpProcessingService.java` | ICP 处理编排：加载 CSV 的 ParsedRecords、解析/解析 PDF 提取检出限（失败回退模板默认）、加载 `ICP_OES_SRSI` 模板、调 `IcpReportService` 构建、存 `ProcessingTask(RESULT_GENERATED)`+`ProcessingResult(PENDING_REVIEW)`、审计。 |
| `backend/src/main/java/com/example/labrecords/service/IcpReportExcelExporter.java` | 用 poi-ooxml 将 `ProcessingResult.resultJson` 渲染为多 sheet xlsx（样品值/平行样/标准点/加标回收率 + 表头校准信息），对齐 W26033 版式。 |
| `backend/src/main/java/com/example/labrecords/dto/IcpProcessRequest.java` | 请求 DTO：`csvFileId(Long)`、`pdfFileIds(List<Long>)`、`parameters(Map)`（可含 `detectionLimit`、`dilutionFactor`、`k`、`spikeAmounts`、`certifiedValues`、`blankSelection`）。 |
| `backend/src/main/java/com/example/labrecords/dto/IcpReportDto.java` | 报告结构的轻量载体/装配器（可选；亦可直接用 `Map`）。封装 `samples/parallelMeans/stdChecks/spikes/metadata`。 |
| `backend/src/main/java/com/example/labrecords/api/IcpProcessingController.java` | `POST /api/icp/process`（`IcpProcessRequest`）、`GET /api/icp/report/{resultId}/export`（xlsx）。 |
| `backend/src/main/java/com/example/labrecords/domain/ReferenceData.java` | **（可选，用于留痕）** 液相标准差提取结果实体：`instrument/element/dataType="LIQUID_STD_SD"/sdValue/detectionLimit/sourceFileId/fallback/rawText/createdBy/createdAt`。 |
| `backend/src/main/java/com/example/labrecords/repository/ReferenceDataRepository.java` | （可选）`ReferenceData` 的 JPA 仓库。 |

### 2.2 修改文件（后端）

| 路径 | 改动 |
|---|---|
| `backend/pom.xml` | `<dependencies>` 新增 `pdfbox 3.0.3`。 |
| `backend/src/main/java/com/example/labrecords/api/ReferenceDataController.java` | 新增 `POST /api/reference/liquid-std`（`MultipartFile[]` PDF），调用 `ReferenceDataService.uploadLiquidStd`。 |
| `backend/src/main/java/com/example/labrecords/service/ReferenceDataService.java` | 新增 `uploadLiquidStd(MultipartFile[])`：逐个用 `ReferenceDataPdfParser` 解析 → 合并每元素 SD → 派生检出限 `k×SD` →（可选）存 `ReferenceData` → 返回 `{detectionLimit, source:"PDF"\|"TEMPLATE_FALLBACK", details}`。 |
| `backend/src/main/java/com/example/labrecords/config/DataInitializer.java` | `run()` 末尾追加：`ICP-OES-001` 仪器（`parserKey="icp_csv"`）+ `ICP_OES_SRSI` 模板及其 `TemplateVersion`（contentJson 见 §7）。**不改动** UV_VIS 段。 |

### 2.3 新建/修改文件（前端）

| 路径 | 职责/改动 |
|---|---|
| `frontend/src/views/IcpImportView.vue`（新建） | ICP 导入页：仪器锁定 `ICP-OES-001`；三段上传槽（CSV 必填 + Si PDF + Sr PDF 选填）；先调 `/api/imports` 导入 CSV、再调 `/api/reference/liquid-std` 解析 PDF；解析预览卡片（样品数/元素/空白/检出限来源/回退提示）；「生成报告」调 `/api/icp/process`。 |
| `frontend/src/views/IcpReportView.vue`（新建） | 报告视图：4 张表（样品检测/计算/报告值、平行样均值、标准点核查、加标回收率），超标标红；右上「导出 xlsx」按钮。 |
| `frontend/src/router.js`（修改） | `children` 新增 `{ path:'icp-import', … IcpImportView }`、`{ path:'icp-report', … IcpReportView }`。 |
| `frontend/src/api.js`（修改） | 新增 `uploadIcpCsv`、`uploadLiquidStd`、`createIcpProcess`、`getIcpReport`、`exportIcpReport`。 |
| `frontend/src/layouts/WorkbenchLayout.vue`（修改） | `navItems` 增加 `{ to:'/icp-import', label:'ICP 导入', icon:FlaskConical }`、`{ to:'/icp-report', label:'ICP 报告', icon:LayoutGrid }`（受 `hasRole` 控制可见性，沿用现有 `visibleItems` 机制）。 |
| `frontend/src/views/ReferenceView.vue`（修改，P1 可选） | 「基础数据」页增加「上传液相标准差 PDF」区，复用 `/api/reference/liquid-std` 展示提取 SD 与派生检出限。 |

---

## 3. 数据结构与接口（类图 + 伪代码）

### 3.1 类图（Mermaid，另存 `docs/ICP_class_diagram.mermaid`）

```mermaid
classDiagram
    class InstrumentFileParser {
        <<interface>>
        +supports(parserKey, filename, contentType) boolean
        +parse(file, ctx) List~ParsedRow~
    }
    class Ordered {
        <<interface>>
        +getOrder() int
    }
    class IcpCsvInstrumentFileParser {
        -normalizeRow(raw) ParsedRow
        +supports(parserKey, filename, contentType) boolean
        +parse(file, ctx) List~ParsedRow~
        +getOrder() int
    }
    class ReferenceDataPdfParser {
        +parsePdf(path) LiquidStdResult
    }
    class LiquidStdResult {
        +Map~String,BigDecimal~ elementSd
        +int k
        +String sourceFileName
        +boolean fallback
    }
    class IcpReportService {
        +build(rows, templateContent, detectionLimit, params) Map
        -blankMean(rows, element) BigDecimal
        -round(element, value) BigDecimal
        -formatReport(element, value, dl) String
        -parallelMeans(rows) List
        -stdChecks(rows, certified) List
        -spikeRecovery(rows, spiked) List
    }
    class IcpProcessingService {
        +process(IcpProcessRequest) Map
        -resolveDetectionLimit(req, pdfs) Map
    }
    class IcpProcessRequest {
        +Long csvFileId
        +List~Long~ pdfFileIds
        +Map~String,Object~ parameters
    }
    class IcpReportExcelExporter {
        +export(resultJson) byte[]
    }
    class ReferenceDataService {
        +uploadLiquidStd(files) Map
    }
    class DataInitializer {
        +run(args) void
    }
    class ParserRegistry {
        +resolve(parserKey, filename, contentType) InstrumentFileParser
    }
    class RawFile
    class ParsedRecord
    class TemplateVersion
    class ProcessingTemplate
    class ProcessingTask
    class ProcessingResult
    class ReferenceData
    class Instrument

    InstrumentFileParser <|.. IcpCsvInstrumentFileParser
    Ordered <|.. IcpCsvInstrumentFileParser
    ParserRegistry o-- InstrumentFileParser
    IcpProcessingService --> IcpReportService
    IcpProcessingService --> ReferenceDataPdfParser
    IcpProcessingService --> RawFile
    IcpProcessingService --> ParsedRecord
    IcpProcessingService --> ProcessingTask
    IcpProcessingService --> ProcessingResult
    IcpProcessingService ..> IcpProcessRequest : uses
    IcpReportService ..> TemplateVersion : reads contentJson
    IcpReportExcelExporter --> ProcessingResult
    ReferenceDataService --> ReferenceDataPdfParser
    ReferenceDataPdfParser ..> ReferenceData : saves(optional)
    ReferenceDataPdfParser ..> LiquidStdResult : returns
    DataInitializer --> Instrument
    DataInitializer --> ProcessingTemplate
    ProcessingTemplate "1" *-- "1" TemplateVersion : currentVersion
    ProcessingTask "1" *-- "1" ProcessingResult : task
    RawFile "1" o-- "*" ParsedRecord : records
```

### 3.2 关键类伪代码

**IcpCsvInstrumentFileParser（解析器，最高优先级）**
```java
@Component
public class IcpCsvInstrumentFileParser implements InstrumentFileParser, Ordered {
  public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }      // 排在最前，避免与 CsvInstrumentFileParser 歧义
  public boolean supports(String parserKey, String filename, String ct) {
    return "icp_csv".equals(parserKey);                            // 仅按 key 匹配，不按扩展名
  }
  public List<ParsedRow> parse(Path file, ParseContext ctx) {
    // commons-csv 读表头+数据；逐行 normalizeRow(...)
  }
  private ParsedRow normalizeRow(int idx, Map<String,String> raw) {
    // raw key 经 normalizeKey 后: sample_id / line / view / conc._mg_l / units / date_sample
    String sampleId = raw.get("sample_id");
    String view      = raw.get("view");          // 例 "Si 251.611 r" / "Sr 407.771 r"
    Element e        = parseElement(view);       // -> element=Si/Sr, wavelength=251.611/407.771
    BigDecimal conc  = new BigDecimal(raw.get("conc._mg_l"));
    String sampleType = classify(sampleId);      // BLK*->blank, STD*->standard, *+->spike, 含"平行"->parallel, 其它->sample
    Map<String,Object> norm = new LinkedHashMap<>();
    norm.put("sampleId", sampleId);
    norm.put("sampleType", sampleType);
    norm.put("element", e.symbol);
    norm.put("wavelength", e.wavelength);
    norm.put("concentration", conc);
    norm.put("unit", raw.get("units"));          // mg/L
    norm.put("dateSample", raw.get("date_sample"));
    // warnings: 缺 concentration / 无法识别 element / 无法识别 sampleType
    return new ParsedRow(idx, raw, norm, warnings);
  }
}
```

**IcpProcessRequest（DTO）**
```java
public record IcpProcessRequest(
    Long csvFileId,
    List<Long> pdfFileIds,
    Map<String, Object> parameters   // detectionLimit:{Sr,Si}, dilutionFactor, k, spikeAmounts, certifiedValues, blankSelection
) {}
```

**IcpReportService.build 输出（resultJson 结构，对齐 PRD §7，见 §7）**：`Map` 含 `method/instrument/detectionLimitSource/detectionLimit/blank/samples/parallelMeans/stdChecks/spikes/metadata`。

---

## 4. 程序调用流程（时序图，另存 `docs/ICP_sequence_diagram.mermaid`）

```mermaid
sequenceDiagram
    actor U as 上传员(前端)
    participant IV as IcpImportView
    participant IC as ImportController
    participant IS as ImportService
    participant ICP as IcpCsvInstrumentFileParser
    participant RC as ReferenceDataController
    participant RS as ReferenceDataService
    participant PDF as ReferenceDataPdfParser
    participant PC as IcpProcessingController
    participant IPS as IcpProcessingService
    participant IR as IcpReportService
    participant DB as ProcessingResult/Task
    participant AS as AuditService
    participant RV as IcpReportView
    participant EX as IcpReportExcelExporter

    U->>IV: 选 CSV + 2 PDF
    IV->>IC: POST /api/imports(instrumentCode=ICP-OES-001)
    IC->>IS: importRawFile(...)
    IS->>ICP: resolve("icp_csv").parse(...)
    ICP-->>IS: List<ParsedRow>
    IS->>DB: 存 RawFile + ParsedRecords
    IS-->>IV: {file, parsedRecords}

    IV->>RC: POST /api/reference/liquid-std(PDF[])
    RC->>RS: uploadLiquidStd(files)
    RS->>PDF: parsePdf(each)
    PDF-->>RS: LiquidStdResult | null
    RS-->>IV: {detectionLimit(PDF), source:"PDF" | fallback:true}

    IV->>PC: POST /api/icp/process(IcpProcessRequest{csvFileId,pdfFileIds,parameters})
    PC->>IPS: process(req)
    IPS->>DB: 取 ParsedRecords(csv)
    IPS->>IPS: resolveDetectionLimit(req, pdfs)  // 参数 > PDF > 模板默认
    IPS->>IR: build(rows, templateContent, detectionLimit, params)
    IR-->>IPS: report Map(跨行聚合+格式化)
    IPS->>DB: 存 ProcessingTask(RESULT_GENERATED)+ProcessingResult(PENDING_REVIEW)
    IPS->>AS: record(RESULT_GENERATED)
    PC-->>RV: {task, result}

    U->>RV: 查看报告(4 表)
    U->>RV: 点击「导出 xlsx」
    RV->>PC: GET /api/icp/report/{resultId}/export
    PC->>EX: export(resultJson)
    EX-->>U: xlsx(W26033 版式)
```

---

## 5. 任务列表（有序、含依赖、按实现顺序）

> 说明：下面 T1–T10 为团队负责人建议的执行顺序，已标注依赖与产出文件。新增能力均经 `parserKey`/`methodName`/路由隔离，UV_VIS 链路零改动。

- **T1　新增 pdfbox 依赖**
  - 依赖：无
  - 产出：`backend/pom.xml`（新增 `org.apache.pdfbox:pdfbox:3.0.3`）
  - 优先级：P0

- **T2　IcpCsvInstrumentFileParser + 注册**
  - 依赖：T1（仅编译期；运行不依赖 pdfbox）
  - 产出：`backend/.../parser/IcpCsvInstrumentFileParser.java`（implements `InstrumentFileParser`+`Ordered(HIGHEST_PRECEDENCE)`，`supports` 仅匹配 `icp_csv`）
  - 优先级：P0

- **T3　ReferenceDataPdfParser + 参考源上传端点/实体**
  - 依赖：T1
  - 产出：`backend/.../parser/ReferenceDataPdfParser.java`、`backend/.../api/ReferenceDataController.java`(改)、`backend/.../service/ReferenceDataService.java`(改)、`backend/.../domain/ReferenceData.java`(新,可选)、`backend/.../repository/ReferenceDataRepository.java`(新,可选)
  - 优先级：P0

- **T4　IcpReportService（跨行聚合 + 检出限格式化）**
  - 依赖：T2（消费 ParsedRow 的归一化字段）
  - 产出：`backend/.../service/IcpReportService.java`（空白校正/`<检出限` 格式化/平行样均值/标准点核查/加标回收率；输出 PRD §7 结构）
  - 优先级：P0

- **T5　IcpProcessingService + IcpProcessRequest/DTO + 端点**
  - 依赖：T2、T3、T4
  - 产出：`backend/.../service/IcpProcessingService.java`、`backend/.../dto/IcpProcessRequest.java`、`backend/.../dto/IcpReportDto.java`、`backend/.../api/IcpProcessingController.java`（`POST /api/icp/process`、`GET /api/icp/report/{id}/export` 的 process 部分）
  - 优先级：P0

- **T6　DataInitializer 播种 ICP-OES-001 + ICP_OES_SRSI 模板**
  - 依赖：T4（contentJson 结构需先定稿）
  - 产出：`backend/.../config/DataInitializer.java`(改，末尾追加 `orElseGet`)
  - 优先级：P0

- **T7　IcpReportExcelExporter(POI) + 导出端点**
  - 依赖：T5
  - 产出：`backend/.../service/IcpReportExcelExporter.java`、`backend/.../api/IcpProcessingController.java`(补 `GET /api/icp/report/{id}/export`)
  - 优先级：P0

- **T8　前端 IcpImportView + 路由**
  - 依赖：T2、T3、T5（后端契约就绪）
  - 产出：`frontend/src/views/IcpImportView.vue`(新)、`frontend/src/router.js`(改)、`frontend/src/api.js`(改)、`frontend/src/layouts/WorkbenchLayout.vue`(改 nav)
  - 优先级：P1

- **T9　前端 IcpReportView + 导出按钮**
  - 依赖：T7、T8
  - 产出：`frontend/src/views/IcpReportView.vue`(新)、`frontend/src/api.js`(改, export 函数)、`frontend/src/views/ReferenceView.vue`(改,可选上传区)
  - 优先级：P1

- **T10　编译 / 冒烟**
  - 依赖：T1–T9
  - 产出：`mvn -q -pl backend test` 通过；前端 `npm run build` 通过；用样例 CSV+PDF 跑通「导入→报告→导出」闭环；PDF 缺失/图片型验证回退。
  - 优先级：P0

---

## 6. 依赖包列表

```
# 后端 pom.xml 新增
org.apache.pdfbox:pdfbox:3.0.3        # PDF 表格文本提取（仅文本，忽略矢量直线图；无 OCR）
# 已存在、复用（勿重复引入）
org.apache.poi:poi-ooxml:5.3.0        # xlsx 导出
org.apache.commons:commons-csv:1.11.0 # ICP CSV 解析
org.apache.commons:commons-jexl3:3.3  # 既有模板引擎（本次不调用）
```

---

## 7. 共享知识（跨文件约定）

### 7.1 归一化字段统一命名（ICP 解析器输出）
`ParsedRow.normalizedFields` 固定键：`sampleId`(String)、`sampleType`(String: `blank|standard|sample|parallel|spike`)、`element`(String: `Sr|Si`)、`wavelength`(BigDecimal)、`concentration`(BigDecimal, mg/L)、`unit`(String, `mg/L`)、`dateSample`(String)。`rawFields` 键经 `normalizeKey` 规范为 `sample_id/line/view/conc._mg_l/units/date_sample`。

### 7.2 resultJson 结构（直接给 JSON Schema，对齐 PRD §7）
```json
{
  "method": "ICP_OES",
  "instrument": "ICP-OES-001",
  "detectionLimitSource": "PARAMETER | PDF | TEMPLATE_FALLBACK",
  "detectionLimit": { "Sr": 0.04, "Si": 0.52 },
  "blank": { "Sr": 0.0, "Si": 0.0 },
  "samples": [
    {
      "sampleId": "W2600701", "type": "sample",
      "Sr": { "measured": 0.12, "calculated": 0.12, "reported": "0.12", "belowDetection": false },
      "Si": { "measured": 3.4,  "calculated": 3.4,  "reported": "3.4",  "belowDetection": false }
    }
  ],
  "parallelMeans": [
    { "baseId": "W2600701", "Sr": {"mean": 0.12, "reported":"0.12"}, "Si": {"mean": 3.4, "reported":"3.4"} }
  ],
  "stdChecks": [
    { "std": "STD-5", "element": "Sr", "measured": 1.05, "certified": 1.0, "relDev": 0.05, "pass": true, "tolerance": 0.10 },
    { "std": "STD-5", "element": "Si", "measured": 10.5, "certified": 10.0, "relDev": 0.05, "pass": true, "tolerance": 0.10 },
    { "std": "STD-2", "element": "Sr", "measured": 0.40, "certified": 0.40, "relDev": 0.0,  "pass": true, "tolerance": 0.10 }
  ],
  "spikes": [
    { "sampleId": "W2603301+", "element": "Sr", "spiked": 1.0, "recovery": 1.08, "pass": true },
    { "sampleId": "W2603301+", "element": "Si", "spiked": 10.0, "recovery": 1.01, "pass": true }
  ],
  "metadata": {
    "workCurve": "", "calibrationEquation": "",
    "k": 3, "dilutionFactor": 1.0,
    "roundingScale": { "Sr": 2, "Si": 1 },
    "defaultDetectionLimit": { "Sr": 0.04, "Si": 0.52 },
    "certifiedValues": { "STD-5": {"Sr":1.0,"Si":10.0}, "STD-2": {"Sr":0.20,"Si":2.0} },
    "spikeAmounts": { "Sr": 1.0, "Si": 10.0 },
    "blankSelection": ["BLK1","BLK2","BLK+"]
  }
}
```
> `reported` 为字符串：低于检出限时输出 `"<0.04"`/`"<0.52"`（取 `detectionLimit` 实际值）；否则为修约后的数值字符串。

### 7.3 ICP 模板 contentJson 草案（DataInitializer 播种，methodName=ICP_OES, templateCode=ICP_OES_SRSI）
```json
{
  "templateCode": "ICP_OES_SRSI",
  "methodName": "ICP_OES",
  "elements": [
    { "element": "Sr", "wavelength": 407.771, "roundingScale": 2, "defaultDetectionLimit": 0.04 },
    { "element": "Si", "wavelength": 251.611, "roundingScale": 1, "defaultDetectionLimit": 0.52 }
  ],
  "blankSelection": ["BLK1","BLK2","BLK+"],
  "dilutionFactorDefault": 1.0,
  "k": 3,
  "certifiedValues": { "STD-5": {"Sr":1.0,"Si":10.0}, "STD-2": {"Sr":0.20,"Si":2.0} },
  "spikeAmounts": { "Sr": 1.0, "Si": 10.0 },
  "stdTolerance": 0.10,
  "spikeRecoveryRange": [0.8, 1.2],
  "calibration": { "workCurve": "", "calibrationEquation": "" }
}
```

### 7.4 解析器选择约定
- `IcpCsvInstrumentFileParser` 仅靠 `parserKey=="icp_csv"` 命中 + `Ordered.HIGHEST_PRECEDENCE`，与 `CsvInstrumentFileParser` 的扩展名匹配互不干扰（见 §0）。
- 检出限解析优先级：`IcpProcessRequest.parameters.detectionLimit` ＞ PDF 提取（`k×SD`）＞ 模板 `defaultDetectionLimit`；`detectionLimitSource` 记录实际来源，UI 据此标注「回退」。

---

## 8. 待明确事项（需工程师/用户拍板，附默认建议）

| # | 待明确点 | 默认建议（先按此实现，可后续调整） |
|---|---|---|
| 1 | **PDF 表格文本提取策略**：PDF 表格布局未提供，如何稳定把每元素 SD 取出来？ | 用 `PDFTextStripper` 提取全部文本；按行扫描，正则 `(?i)\b(Si|Sr)\b[^\d]*?([0-9]+(?:\.[0-9]+)?)` 取每元素首个数值作为 SD；若同一元素多行，取含 `SD`/`RSD`/`标准差` 标注行，否则取末位数值。无数字/图片型 → 返回 `null` 触发回退。 |
| 2 | **STD-5 相对偏差合格判据**（PRD 提及「5%/3%」含义不明） | 默认 `stdTolerance=0.10`（≤10% 合格）。`5%/3%` 疑为 Sr/Si 方法允差，先不区分元素，统一 10%；用户确认后可改成按元素阈值。 |
| 3 | **稀释倍数 f 来源** | 默认 `f=1`（本批未稀释）；`IcpProcessRequest.parameters.dilutionFactor` 可覆盖；后续如需逐样品录入，扩展 parameters。 |
| 4 | **加标回收率合格范围** | 默认 `spikeRecoveryRange=[0.8,1.2]`（80%–120%）；W26033 实测 Sr 108%/Si 101% 均判合格。 |
| 5 | **空白具体选取规则** | 默认 `blankSelection=["BLK1","BLK2","BLK+"]`，取这些样品同元素浓度均值作 ρ0；仅一个空白则用该值；无空白则 ρ0=0。 |
| 6 | **报告结果落库与复核入口** | 直接复用 `ProcessingResult(PENDING_REVIEW)` + 既有 `ReviewController`(`/api/results/{id}/review`)，ICP 报告作为 resultJson 一种结构；复核员在通用复核页复核（无需专用入口）。 |
| 7 | **ReferenceData 实体是否落地** | 核心链路不依赖持久化（PDF 解析结果经响应返回、再经参数传入 process）。`ReferenceData` 实体/仓库列为**可选**，仅用于留痕追溯；若确认 `spring.jpa.hibernate.ddl-auto=update` 自动建表，则可启用。 |
| 8 | **PDF 与 CSV 的导入次序/原子性** | 推荐前端先 `/api/imports` 导入 CSV（得 csvFileId），再 `/api/reference/liquid-std` 解析 PDF（得检出限），最后 `/api/icp/process` 组装；三者独立、可部分失败（PDF 缺失即回退）。后端不强制事务跨请求。 |
| 9 | **检出限倍数 k** | 默认 `k=3`；若方法规定 3σ/2σ 待确认，模板 `k` 字段可覆盖。 |
| 10 | **Sample ID → sampleType 识别细则**（「平行样」判定） | 默认规则：以 `BLK` 开头→blank；`STD` 开头→standard；以 `+` 结尾→spike；Sample ID 含「平行」子串→parallel；其余→sample。后续可按实际命名微调。 |

---

## 9. 风险与依赖（架构评审要点）

- **解析器歧义**（已解决）：见 §0 的 `Ordered` 方案，零改动既有代码。
- **PDF 稳定性**：图片型/无表格文字 PDF 必须回退至模板默认检出限且流程不中断（§7.4 + T10 冒烟覆盖）。
- **跨行聚合边界**：严禁把聚合/`<检出限` 塞进 `TemplateProcessor`（硬约束，已由 `IcpReportService` 承担）。
- **隔离性**：新端点 `/api/icp/**`、新 `parserKey`、新 `methodName` 确保 UV_VIS 链路零改动（T2/T5/T6 均不改既有实现）。
- **复用**：`ProcessingResult`/`ReviewRecord`/`AuditService` 全量复用，复核侧无需改动。
