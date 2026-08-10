package com.example.labrecords.repository;

import com.example.labrecords.domain.ReferenceData;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 参考数据源（液相标准差 PDF 提取结果）的 JPA 仓库（可选，仅用于留痕追溯）。
 *
 * <p>核心 ICP 处理链路并不依赖该仓库的持久化：PDF 解析结果经
 * {@code ReferenceDataService.uploadLiquidStd} 的响应直接返回，再由前端经参数传入
 * {@code /api/icp/process}。此处仅为审计/追溯提供落地能力。
 */
public interface ReferenceDataRepository extends JpaRepository<ReferenceData, Long> {
  List<ReferenceData> findByElementOrderByCreatedAtDesc(String element);

  List<ReferenceData> findByDataTypeOrderByCreatedAtDesc(String dataType);
}
