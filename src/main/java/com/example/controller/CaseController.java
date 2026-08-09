package com.example.controller;

import com.example.service.CaseTimelineService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 病例相关接口。
 */
@RestController
@RequestMapping("/api/case")
public class CaseController {

    private final CaseTimelineService timelineService;

    public CaseController(CaseTimelineService timelineService) {
        this.timelineService = timelineService;
    }

    @GetMapping("/timeline")
    public List<Map<String, Object>> timeline() {
        return timelineService.timeline();
    }
}
