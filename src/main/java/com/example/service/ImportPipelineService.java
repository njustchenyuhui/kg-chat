package com.example.service;

import com.example.exception.BusinessException;
import com.example.model.ExtractedTriple;
import com.example.model.ImportResult;
import com.example.model.MicroReport;
import com.example.pipeline.DocumentTextExtractor;
import com.example.pipeline.KgImporter;
import com.example.pipeline.PdfToImageConverter;
import com.example.pipeline.ReportParser;
import com.example.pipeline.TripleExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 导入编排：上传文件 → 解析报告 → 抽取三元组 → 构建知识图谱（任务1-4 全链路）。
 */
@Service
public class ImportPipelineService {

    private static final Logger log = LoggerFactory.getLogger(ImportPipelineService.class);

    private final DocumentTextExtractor textExtractor;
    private final ReportParser reportParser;
    private final TripleExtractor tripleExtractor;
    private final KgImporter kgImporter;
    private final PdfToImageConverter pdfToImage;

    public ImportPipelineService(DocumentTextExtractor textExtractor, ReportParser reportParser,
                                 TripleExtractor tripleExtractor, KgImporter kgImporter,
                                 PdfToImageConverter pdfToImage) {
        this.textExtractor = textExtractor;
        this.reportParser = reportParser;
        this.tripleExtractor = tripleExtractor;
        this.kgImporter = kgImporter;
        this.pdfToImage = pdfToImage;
    }

    public ImportResult importFile(MultipartFile file, String sourceTypeParam) throws Exception {
        String fileName = file.getOriginalFilename();
        String sourceType = (sourceTypeParam != null && !sourceTypeParam.trim().isEmpty())
            ? sourceTypeParam.trim() : "检验报告";
        String batchId = UUID.randomUUID().toString();

        ImportResult result = new ImportResult();
        result.setBatchId(batchId);
        result.setReports(new ArrayList<>());

        byte[] bytes = file.getBytes();
        String lower = fileName.toLowerCase();

        try {
            List<MicroReport> reports = new ArrayList<>();
            boolean isImageFile = lower.matches(".*\\.(png|jpg|jpeg|gif|bmp|webp)$");
            boolean isPdf = lower.endsWith(".pdf");

            if (isImageFile) {
                // 图片 → 视觉解析
                List<String> images = pdfToImage.convertToBase64(new ByteArrayInputStream(bytes), fileName);
                for (String img : images) {
                    reports.add(reportParser.parseFromImage(img, "image/png", sourceType));
                }
            } else {
                // 文字类文件 → 提取文字
                String text = textExtractor.extractText(new ByteArrayInputStream(bytes), fileName);
                if (text != null && !text.trim().isEmpty()) {
                    reports.add(reportParser.parseFromText(text, sourceType));
                } else if (isPdf) {
                    // 扫描版 PDF：渲染成图片走视觉
                    log.info("PDF 无文字层，回退为图片视觉解析: {}", fileName);
                    List<String> images = pdfToImage.convertToBase64(new ByteArrayInputStream(bytes), fileName);
                    for (String img : images) {
                        reports.add(reportParser.parseFromImage(img, "image/png", sourceType));
                    }
                } else {
                    throw new BusinessException(0, "无法从文件中提取内容: " + fileName
                        + "（支持 pdf/图片/word/txt；扫描版 PDF 需配置视觉接口）");
                }
            }

            // 抽取三元组 + 建图
            Set<String> nodeNames = new LinkedHashSet<>();
            int tripleCount = 0;
            for (int i = 0; i < reports.size(); i++) {
                MicroReport report = reports.get(i);
                String recordId = batchId + "-" + (i + 1);
                List<ExtractedTriple> triples = tripleExtractor.extract(report, recordId);
                for (ExtractedTriple t : triples) {
                    if (t.getHead() != null) nodeNames.add(t.getHead());
                    if (t.getTail() != null) nodeNames.add(t.getTail());
                }
                kgImporter.saveReport(report, recordId, batchId);
                kgImporter.importTriples(triples, batchId);
                tripleCount += triples.size();
            }

            result.setReports(reports);
            result.setTripleCount(tripleCount);
            result.setNodeCount(nodeNames.size());
            result.setRelationCount(tripleCount);
            result.setSuccess(true);
            log.info("导入完成 batchId={}, 报告={}, 三元组={}, 节点={}",
                batchId, reports.size(), tripleCount, nodeNames.size());
        } catch (Exception e) {
            log.error("导入失败 {}", fileName, e);
            result.setSuccess(false);
            result.getErrors().add("导入失败: " + e.getMessage());
        }
        return result;
    }
}
