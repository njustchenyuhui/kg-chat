package com.example.service;

import com.example.exception.BusinessException;
import com.example.model.ImportResult;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 知识更新流程（doc/prompt/知识更新流程_flow.md）：
 * 上传文件 → 分类 → 暂存待确认 → 用户确认/超时自动 → 执行导入更新图谱。
 * 运行时行为（确认超时、指令等）由前端 + flow.md 驱动。
 */
@Service
public class KnowledgeUpdateService {

    private final ExcelImportService excelImportService;
    private final ClsiImportService clsiImportService;
    private final int confirmTimeoutSeconds;
    private final Map<String, PendingFile> pending = new ConcurrentHashMap<>();

    public KnowledgeUpdateService(ExcelImportService excelImportService, ClsiImportService clsiImportService,
                                  @org.springframework.beans.factory.annotation.Value("${import.confirm-timeout-seconds:3}") int confirmTimeoutSeconds) {
        this.excelImportService = excelImportService;
        this.clsiImportService = clsiImportService;
        this.confirmTimeoutSeconds = confirmTimeoutSeconds;
    }

    /** 分类并暂存文件，返回确认信息 */
    public Map<String, Object> classify(byte[] bytes, String filename) {
        String type = classifyType(filename);
        String pendingId = UUID.randomUUID().toString();
        pending.put(pendingId, new PendingFile(type, bytes, filename));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("pendingId", pendingId);
        r.put("fileType", type);
        r.put("fileName", filename);
        r.put("summary", buildSummary(type, filename));
        r.put("confirmTimeout", confirmTimeoutSeconds);
        return r;
    }

    /** 执行待确认文件的导入 */
    public ImportResult execute(String pendingId) {
        PendingFile pf = pending.remove(pendingId);
        if (pf == null) {
            throw new BusinessException(0, "待处理文件不存在或已过期，请重新上传");
        }
        try {
            if ("CLSI".equals(pf.type)) {
                return clsiImportService.importClsi(pf.bytes, pf.filename);
            }
            return excelImportService.importExcel(pf.bytes, pf.filename);
        } catch (Exception e) {
            ImportResult r = new ImportResult();
            r.setSuccess(false);
            r.getErrors().add("导入失败: " + e.getMessage());
            return r;
        }
    }

    /** 取消待确认文件 */
    public void cancel(String pendingId) {
        pending.remove(pendingId);
    }

    private String classifyType(String filename) {
        if (filename == null) return "其他";
        String lower = filename.toLowerCase();
        if (lower.contains("clsi") || lower.contains("m100")) return "CLSI";
        if (lower.endsWith(".xls") || lower.endsWith(".xlsx")) return "药敏报告";
        return "其他";
    }

    private String buildSummary(String type, String filename) {
        String name = filename == null ? "" : filename;
        if ("CLSI".equals(type)) {
            return "药敏试验标准（CLSI M100）文件：" + name;
        }
        if ("药敏报告".equals(type)) {
            String microbe = name.replaceAll("(?i)\\.xlsx?$", "").trim();
            return "药敏报告（" + microbe + "）：Excel 药敏数据";
        }
        return "文件：" + name + "（暂不识别，可手动用对话指令处理）";
    }

    private static class PendingFile {
        final String type;
        final byte[] bytes;
        final String filename;
        PendingFile(String type, byte[] bytes, String filename) {
            this.type = type; this.bytes = bytes; this.filename = filename;
        }
    }
}
