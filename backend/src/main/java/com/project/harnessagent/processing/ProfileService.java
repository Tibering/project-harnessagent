package com.project.harnessagent.processing;

import com.project.harnessagent.dto.processing.ProfileSummaryResponse;
import com.project.harnessagent.dto.processing.ProfileVersionResponse;
import com.project.harnessagent.entity.processing.ProcessingProfileEntity;
import com.project.harnessagent.entity.processing.ProcessingProfileVersionEntity;
import com.project.harnessagent.exception.BizException;
import com.project.harnessagent.exception.ErrorCode;
import com.project.harnessagent.mapper.processing.ProcessingProfileMapper;
import com.project.harnessagent.mapper.processing.ProcessingProfileVersionMapper;
import com.project.harnessagent.processing.config.WorkflowConfig;
import com.project.harnessagent.processing.config.WorkflowConfigParser;
import com.project.harnessagent.processing.config.WorkflowConfigValidator;
import com.project.harnessagent.service.file.FileTimes;
import com.project.harnessagent.service.file.TenantContext;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 方案与不可变版本管理：发布即冻结，修改只能产生新 revision。
 */
@Service
public class ProfileService {

    private final ProcessingProfileMapper profileMapper;
    private final ProcessingProfileVersionMapper versionMapper;
    private final WorkflowConfigParser parser;
    private final TenantContext tenantContext;

    public ProfileService(
            ProcessingProfileMapper profileMapper,
            ProcessingProfileVersionMapper versionMapper,
            WorkflowConfigParser parser,
            TenantContext tenantContext) {
        this.profileMapper = profileMapper;
        this.versionMapper = versionMapper;
        this.parser = parser;
        this.tenantContext = tenantContext;
    }

    public ProfileVersionResponse create(String code, String name, String configuration) {
        WorkflowConfig config = parser.parse(configuration);
        WorkflowConfigValidator.validate(config);
        requireMatchingCode(code, config);
        if (profileMapper.selectByCode(tenantContext.tenantId(), code) != null) {
            throw new BizException(ErrorCode.CONFLICT, "方案已存在：" + code);
        }
        OffsetDateTime now = OffsetDateTime.now();
        ProcessingProfileEntity profile = new ProcessingProfileEntity();
        profile.setId(UUID.randomUUID());
        profile.setTenantId(tenantContext.tenantId());
        profile.setCode(code);
        profile.setName(name);
        profile.setCreatedAt(now);
        profile.setUpdatedAt(now);
        try {
            profileMapper.insert(profile);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.CONFLICT, "方案已存在：" + code);
        }
        return insertVersion(profile, configuration, 1, now);
    }

    public ProfileVersionResponse publish(String code, String configuration) {
        ProcessingProfileEntity profile = requireProfile(code);
        WorkflowConfig config = parser.parse(configuration);
        WorkflowConfigValidator.validate(config);
        requireMatchingCode(code, config);
        int revision = versionMapper.maxRevision(profile.getId()) + 1;
        OffsetDateTime now = OffsetDateTime.now();
        ProcessingProfileEntity update = new ProcessingProfileEntity();
        update.setId(profile.getId());
        update.setName(config.name());
        update.setUpdatedAt(now);
        profileMapper.updateById(update);
        return insertVersion(profile, configuration, revision, now);
    }

    public List<ProfileSummaryResponse> list() {
        List<ProfileSummaryResponse> result = new ArrayList<>();
        List<ProcessingProfileEntity> profiles = profileMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<
                        ProcessingProfileEntity>()
                        .eq(ProcessingProfileEntity::getTenantId, tenantContext.tenantId())
                        .orderByAsc(ProcessingProfileEntity::getCode));
        for (ProcessingProfileEntity profile : profiles) {
            result.add(new ProfileSummaryResponse(
                    profile.getCode(),
                    profile.getName(),
                    versionMapper.maxRevision(profile.getId()),
                    FileTimes.format(profile.getCreatedAt())));
        }
        return result;
    }

    public ProfileVersionResponse version(String code, int revision) {
        ProcessingProfileEntity profile = requireProfile(code);
        ProcessingProfileVersionEntity version = versionMapper.selectRevision(profile.getId(), revision);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "方案版本不存在：" + code + "@" + revision);
        }
        return toResponse(profile.getCode(), version);
    }

    /** 运行创建时调用：返回固定版本的实体与解析后的配置。 */
    public ResolvedProfile resolve(String code, int revision) {
        ProcessingProfileEntity profile = requireProfile(code);
        ProcessingProfileVersionEntity version = versionMapper.selectRevision(profile.getId(), revision);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "方案版本不存在：" + code + "@" + revision);
        }
        WorkflowConfig config = parser.parse(version.getConfiguration());
        WorkflowConfigValidator.validate(config);
        return new ResolvedProfile(profile, version, config);
    }

    public record ResolvedProfile(
            ProcessingProfileEntity profile,
            ProcessingProfileVersionEntity version,
            WorkflowConfig config) {
    }

    public ProcessingProfileVersionEntity versionEntity(UUID versionId) {
        ProcessingProfileVersionEntity version = versionMapper.selectById(versionId);
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "流程版本不存在：" + versionId);
        }
        return version;
    }

    public String codeOf(UUID profileId) {
        ProcessingProfileEntity profile = profileMapper.selectById(profileId);
        return profile == null ? null : profile.getCode();
    }

    private ProfileVersionResponse insertVersion(
            ProcessingProfileEntity profile, String configuration, int revision,
            OffsetDateTime now) {
        ProcessingProfileVersionEntity version = new ProcessingProfileVersionEntity();
        version.setId(UUID.randomUUID());
        version.setProfileId(profile.getId());
        version.setRevision(revision);
        version.setConfiguration(configuration);
        version.setChecksum(Hashes.sha256(configuration));
        version.setCreatedBy(tenantContext.operatorName());
        version.setCreatedAt(now);
        try {
            versionMapper.insert(version);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.CONFLICT,
                    "方案版本已存在，请重试：" + profile.getCode() + "@" + revision);
        }
        return toResponse(profile.getCode(), version);
    }

    private ProcessingProfileEntity requireProfile(String code) {
        ProcessingProfileEntity profile = profileMapper.selectByCode(
                tenantContext.tenantId(), code);
        if (profile == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "方案不存在：" + code);
        }
        return profile;
    }

    private void requireMatchingCode(String code, WorkflowConfig config) {
        if (!code.equals(config.code())) {
            throw new BizException(ErrorCode.VALIDATION_FAILED,
                    "配置中的 code 与请求不一致：" + config.code() + " / " + code);
        }
    }

    private ProfileVersionResponse toResponse(
            String code, ProcessingProfileVersionEntity version) {
        return new ProfileVersionResponse(
                code,
                version.getRevision(),
                version.getChecksum(),
                version.getConfiguration(),
                FileTimes.format(version.getCreatedAt()),
                version.getCreatedBy());
    }
}
