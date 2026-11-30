package com.mnm.api.admin;

import com.mnm.api.global.ai.AiClient;
import com.mnm.api.global.ai.AiClient.Model;
import com.mnm.api.global.ai.AiClient.ModelSettings;
import com.mnm.api.global.ai.AiClient.ModelsResult;
import com.mnm.api.global.ai.AiException;
import com.mnm.api.global.error.BusinessException;
import com.mnm.api.global.error.ErrorCode;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A-S07 모델 관리 (ADM-10). MLflow 는 AI 서버가 읽고 쓰고 바로 적용한다 (mnm-ai mlops/serving "모델 관리").
 * 여기서는 AI 서버를 부르고, 바꾸기가 성공하면 감사 기록을 남긴다
 */
@Slf4j
@Service
@RequiredArgsConstructor
class AdminModelService {

    /** AI 서버가 관리하는 모델. 경로에 그대로 들어가므로 이 값만 받는다 */
    static final Set<String> FEATURES = Set.of("part_check", "behavior");

    private final AiClient aiClient;
    private final AdminSupport support;

    ModelsResult models() {
        return ai(aiClient::models);
    }

    /** 승격. 감사 기록 대상 = model_{feature} #버전 */
    @Transactional
    Model promote(Long adminId, String feature, String version) {
        known(feature);
        Model model = ai(() -> aiClient.promote(feature, version));
        support.audit(adminId, "promote", "model_" + feature, versionId(model.servingVersion()));
        return model;
    }

    /** 되돌리기. 감사 기록 대상 = 되돌린 뒤의 운영 버전 */
    @Transactional
    Model rollback(Long adminId, String feature) {
        known(feature);
        Model model = ai(() -> aiClient.rollback(feature));
        support.audit(adminId, "rollback", "model_" + feature, versionId(model.servingVersion()));
        return model;
    }

    /** 부위 확인 대체 경로 켜기/끄기 */
    @Transactional
    ModelSettings updateSettings(Long adminId, boolean partFallbackVision) {
        ModelSettings settings = ai(() -> aiClient.updateSettings(partFallbackVision));
        support.audit(adminId, partFallbackVision ? "enable" : "disable", "part_fallback", null);
        return settings;
    }

    private static void known(String feature) {
        if (!FEATURES.contains(feature)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "없는 모델");
        }
    }

    /** MLflow 버전 번호는 정수. 아니면 감사 기록에 번호 없이 남긴다 */
    private static Long versionId(String version) {
        try {
            return version == null ? null : Long.valueOf(version);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** AI 서버 오류(detail.reason)를 어드민 오류 코드로. 문구는 운영자가 다음에 할 일을 알 수 있게 */
    private static <T> T ai(Supplier<T> call) {
        try {
            return call.get();
        } catch (AiException e) {
            log.warn("모델 관리 실패: {}", e.getMessage());
            String reason = e.getReason();
            throw switch (reason == null ? "" : reason) {
                case "not_found" -> new BusinessException(ErrorCode.NOT_FOUND,
                        "모델 저장소에 없는 버전이에요. 화면을 새로 고쳐 주세요.", reason);
                case "not_switchable" -> new BusinessException(ErrorCode.CONFLICT,
                        "이 버전은 지금 AI 서버에 올라간 모델과 달라 바로 바꿀 수 없어요. AI 서버 배포가 필요해요.", reason);
                case "no_previous" -> new BusinessException(ErrorCode.CONFLICT, "되돌릴 직전 버전이 없어요.", reason);
                case "not_available" -> new BusinessException(ErrorCode.CONFLICT,
                        "AI 서버에 대체 경로 설정이 없어 켤 수 없어요. AI 서버 담당자에게 물어보세요.", reason);
                case "bad_request" -> new BusinessException(ErrorCode.INVALID_INPUT, reason);
                default -> new BusinessException(ErrorCode.MODEL_ADMIN_FAIL, reason);
            };
        }
    }
}
