package com.example.controller;

import com.example.model.ImportResult;
import com.example.service.KnowledgeUpdateService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.Map;

/**
 * 知识更新交互流程（上传 → 分类 → 确认 → 执行更新）。
 */
@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeUpdateService service;

    public KnowledgeController(KnowledgeUpdateService service) {
        this.service = service;
    }

    /** 上传并分类，返回待确认信息 */
    @PostMapping("/classify")
    public Map<String, Object> classify(@RequestParam("file") MultipartFile file) {
        try {
            return service.classify(file.getBytes(), file.getOriginalFilename());
        } catch (Exception e) {
            return Collections.singletonMap("error", "上传失败: " + e.getMessage());
        }
    }

    /** 执行待确认文件的导入更新 */
    @PostMapping("/execute")
    public ImportResult execute(@RequestBody Map<String, String> body) {
        return service.execute(body.get("pendingId"));
    }

    /** 取消待确认 */
    @PostMapping("/cancel")
    public Map<String, Object> cancel(@RequestBody Map<String, String> body) {
        service.cancel(body.get("pendingId"));
        return Collections.singletonMap("ok", true);
    }
}
