package com.mnm.api.admin;

import com.mnm.api.global.ai.AiClient.Model;
import com.mnm.api.global.ai.AiClient.ModelSettings;
import com.mnm.api.global.ai.AiClient.ModelsResult;
import com.mnm.api.global.config.ApiPaths;
import com.mnm.api.global.response.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.ADMIN + "/models")
@RequiredArgsConstructor
class AdminModelController {

    private final AdminModelService modelService;

    /** version: MLflow 모델 버전 번호 */
    record PromoteRequest(@NotBlank(message = "올릴 버전을 골라 주세요.")
            @Pattern(regexp = "\\d{1,9}", message = "버전 번호를 다시 확인해 주세요.") String version) {
    }

    record SettingsRequest(@NotNull(message = "켜기·끄기를 골라 주세요.") Boolean partFallbackVision) {
    }

    @Operation(summary = "모델 목록 (ADM-10, A-S07)",
            description = "AI 서버가 MLflow 에서 읽은 모델별 버전·지표·운영 버전과 대체 경로 상태. "
                    + "registry.status = unavailable 이면 MLflow 에 연결되지 않아 versions 가 비어 있다")
    @GetMapping
    BaseResponse<ModelsResult> models() {
        return BaseResponse.of(modelService.models());
    }

    @Operation(summary = "승격 (ADM-10, A-S07)",
            description = "feature(part_check · behavior)의 version 을 운영 버전으로. 직전 운영 버전은 되돌리기 대상으로 남는다. "
                    + "감사 기록 promote. 가중치가 달라 바꿀 수 없는 버전이면 CONFLICT-409")
    @PostMapping("/{feature}/promote")
    BaseResponse<Model> promote(@AuthenticationPrincipal Jwt jwt, @PathVariable String feature,
            @Valid @RequestBody PromoteRequest request) {
        return BaseResponse.of(modelService.promote(AdminSupport.userId(jwt), feature, request.version()));
    }

    @Operation(summary = "되돌리기 (ADM-10, A-S07)",
            description = "직전 운영 버전으로. 감사 기록 rollback. 직전 버전이 없으면 CONFLICT-409")
    @PostMapping("/{feature}/rollback")
    BaseResponse<Model> rollback(@AuthenticationPrincipal Jwt jwt, @PathVariable String feature) {
        return BaseResponse.of(modelService.rollback(AdminSupport.userId(jwt), feature));
    }

    @Operation(summary = "부위 확인 대체 경로 켜기/끄기 (ADM-10, A-S07)",
            description = "OpenAI Vision 대체·재확인 경로. 감사 기록 enable · disable. AI 서버에 키가 없어 켤 수 없으면 CONFLICT-409")
    @PutMapping("/settings")
    BaseResponse<ModelSettings> settings(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SettingsRequest request) {
        return BaseResponse.of(modelService.updateSettings(AdminSupport.userId(jwt), request.partFallbackVision()));
    }
}
