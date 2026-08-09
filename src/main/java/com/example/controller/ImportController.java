package com.example.controller;

import com.example.model.ImportResult;
import com.example.service.ClsiImportService;
import com.example.service.ExcelImportService;
import com.example.service.ImportPipelineService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档导入（20260806.md 任务1）：上传检验/药敏报告素材（pdf/图片/word/txt），
 * 以及结构化的 Excel 检验数据（.xls/.xlsx，每文件一个菌种）。
 */
@RestController
@RequestMapping("/api")
public class ImportController {

    private final ImportPipelineService importPipelineService;
    private final ExcelImportService excelImportService;
    private final ClsiImportService clsiImportService;

    public ImportController(ImportPipelineService importPipelineService, ExcelImportService excelImportService,
                            ClsiImportService clsiImportService) {
        this.importPipelineService = importPipelineService;
        this.excelImportService = excelImportService;
        this.clsiImportService = clsiImportService;
    }

    @PostMapping("/import")
    public ImportResult importDocument(@RequestParam("file") MultipartFile file,
                                       @RequestParam(value = "sourceType", required = false) String sourceType) {
        try {
            String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
            if (name.endsWith(".xls") || name.endsWith(".xlsx")) {
                return excelImportService.importExcel(file.getBytes(), file.getOriginalFilename());
            }
            return importPipelineService.importFile(file, sourceType);
        } catch (Exception e) {
            ImportResult result = new ImportResult();
            result.setSuccess(false);
            result.getErrors().add("导入失败: " + e.getMessage());
            return result;
        }
    }

    @PostMapping("/import/excel")
    public ImportResult importExcel(@RequestParam("file") MultipartFile file) {
        try {
            return excelImportService.importExcel(file.getBytes(), file.getOriginalFilename());
        } catch (Exception e) {
            ImportResult result = new ImportResult();
            result.setSuccess(false);
            result.getErrors().add("导入失败: " + e.getMessage());
            return result;
        }
    }

    @PostMapping("/import/clsi")
    public ImportResult importClsi(@RequestParam("file") MultipartFile file) {
        try {
            return clsiImportService.importClsi(file.getBytes(), file.getOriginalFilename());
        } catch (Exception e) {
            ImportResult result = new ImportResult();
            result.setSuccess(false);
            result.getErrors().add("CLSI 导入失败: " + e.getMessage());
            return result;
        }
    }
}
