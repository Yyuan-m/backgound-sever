package com.car.rental.module.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.car.rental.common.exception.BusinessException;
import com.car.rental.entity.OperationLog;
import com.car.rental.entity.SysUser;
import com.car.rental.mapper.SysUserMapper;
import com.car.rental.module.system.mapper.OperationLogMapper;
import com.car.rental.module.system.service.OperationLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class OperationLogServiceImpl implements OperationLogService {

    private final OperationLogMapper operationLogMapper;
    private final SysUserMapper sysUserMapper;

    @Override
    public IPage<OperationLog> getList(Integer pageNum, Integer pageSize, String module, String action, String operator, Integer status) {
        Page<OperationLog> page = new Page<>(pageNum != null ? pageNum : 1, pageSize != null ? pageSize : 10);
        LambdaQueryWrapper<OperationLog> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(module)) {
            wrapper.like(OperationLog::getModule, module);
        }
        if (StringUtils.hasText(action)) {
            wrapper.like(OperationLog::getAction, action);
        }
        if (StringUtils.hasText(operator)) {
            wrapper.like(OperationLog::getOperator, operator);
        }
        if (status != null) {
            wrapper.eq(OperationLog::getStatus, status);
        }
        wrapper.orderByDesc(OperationLog::getCreatedAt);
        IPage<OperationLog> result = operationLogMapper.selectPage(page, wrapper);
        fillOperatorName(result.getRecords());
        return result;
    }

    @Override
    public OperationLog getById(Long id) {
        OperationLog log = operationLogMapper.selectById(id);
        if (log == null) {
            throw new BusinessException("操作日志不存在");
        }
        fillOperatorName(List.of(log));
        return log;
    }

    @Override
    public void saveLog(OperationLog log) {
        if (log == null) {
            return;
        }
        try {
            if (log.getCreatedAt() == null) {
                log.setCreatedAt(LocalDateTime.now());
            }
            operationLogMapper.insert(log);
        } catch (Exception e) {
            // 日志写入失败不影响主流程
            org.slf4j.LoggerFactory.getLogger(OperationLogServiceImpl.class)
                    .warn("写入操作日志失败: {}", e.getMessage());
        }
    }

    @Override
    public List<OperationLog> getForExport(List<Long> ids, String module, String action, String operator, Integer status) {
        LambdaQueryWrapper<OperationLog> wrapper = new LambdaQueryWrapper<>();
        // ids 非空时按 ids 精确导出，忽略其他筛选
        if (ids != null && !ids.isEmpty()) {
            wrapper.in(OperationLog::getId, ids);
        } else {
            if (StringUtils.hasText(module)) {
                wrapper.like(OperationLog::getModule, module);
            }
            if (StringUtils.hasText(action)) {
                wrapper.like(OperationLog::getAction, action);
            }
            if (StringUtils.hasText(operator)) {
                wrapper.like(OperationLog::getOperator, operator);
            }
            if (status != null) {
                wrapper.eq(OperationLog::getStatus, status);
            }
        }
        wrapper.orderByDesc(OperationLog::getCreatedAt);
        List<OperationLog> list = operationLogMapper.selectList(wrapper);
        fillOperatorName(list);
        return list;
    }

    /**
     * 批量填充 operatorName（操作人显示名）：
     * - operator 为纯数字（历史 AOP 数据存的是 userId）：按 id 查 sys_user
     * - operator 为非数字（存的是 username）：按 username 查 sys_user
     * 显示名优先取昵称 nickname（中文），无昵称时回退 username；
     * 查不到用户时沿用原值（数字显示"用户{id}"）；operator 为空显示"系统"，anonymous 显示"匿名"。
     */
    private void fillOperatorName(List<OperationLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return;
        }
        // 分别收集历史 userId 与 username，用于批量查询用户表
        Set<Long> userIds = new HashSet<>();
        Set<String> usernames = new HashSet<>();
        for (OperationLog log : logs) {
            String op = log.getOperator();
            if (op == null || op.isEmpty() || "anonymous".equalsIgnoreCase(op)) {
                continue;
            }
            if (op.matches("\\d+")) {
                userIds.add(Long.valueOf(op));
            } else {
                usernames.add(op);
            }
        }

        // 批量查询用户表，建立 userId / username → 用户 映射
        Map<Long, SysUser> userById = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (SysUser user : sysUserMapper.selectBatchIds(userIds)) {
                userById.put(user.getId(), user);
            }
        }
        Map<String, SysUser> userByName = new HashMap<>();
        if (!usernames.isEmpty()) {
            List<SysUser> users = sysUserMapper.selectList(
                    new LambdaQueryWrapper<SysUser>().in(SysUser::getUsername, usernames));
            for (SysUser user : users) {
                userByName.put(user.getUsername(), user);
            }
        }

        // 填充 operatorName：优先昵称（中文显示名），其次 username
        for (OperationLog log : logs) {
            String op = log.getOperator();
            if (op == null || op.isEmpty()) {
                log.setOperatorName("系统");
            } else if ("anonymous".equalsIgnoreCase(op)) {
                log.setOperatorName("匿名");
            } else {
                boolean isUserId = op.matches("\\d+");
                SysUser user = isUserId ? userById.get(Long.valueOf(op)) : userByName.get(op);
                if (user != null) {
                    log.setOperatorName(StringUtils.hasText(user.getNickname())
                            ? user.getNickname() : user.getUsername());
                } else {
                    log.setOperatorName(isUserId ? "用户" + op : op);
                }
            }
        }
    }
}