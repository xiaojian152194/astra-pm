package com.astra.pm.ai;

import com.astra.pm.kb.KbBinding;
import com.astra.pm.kb.KbBindingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * kb_search 的桥接层。
 * 知识库适配器（WeKnoraClient）由 kb 模块提供，这里**不硬依赖**它的类型：
 * 用 Class.forName + ApplicationContext 反射查找，找不到或调用失败就返回空数组，
 * 让 AI 对话降级为纯模型回答，不阻断主线。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiKbBridge {

    private static final List<String> CLIENT_CLASS_NAMES = List.of(
            "com.astra.pm.kb.WeKnoraClient",
            "com.astra.pm.kb.WeKnoraService",
            "com.astra.pm.kb.KbService",
            "com.astra.pm.kb.KnowledgeService");

    private static final List<String> CLIENT_BEAN_NAMES = List.of(
            "weKnoraClient", "weknoraClient", "kbService", "knowledgeService");

    private static final List<String> SEARCH_METHOD_NAMES = List.of(
            "search", "searchKnowledge", "searchChunks", "retrieve", "query");

    private final ApplicationContext applicationContext;
    private final KbBindingRepository bindingRepository;
    private final ObjectMapper objectMapper;

    public List<Map<String, Object>> search(Long workspaceId, Long projectId, List<String> kbIds,
                                            String query, int matchCount) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        List<String> ids = (kbIds == null || kbIds.isEmpty()) ? boundKbIds(workspaceId, projectId) : distinct(kbIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        Object client = findClient();
        if (client == null) {
            return List.of();
        }
        int count = Math.max(1, Math.min(matchCount, 20));
        List<Object> raws = new ArrayList<>();
        for (Method method : candidates(client.getClass())) {
            try {
                raws.addAll(invokeAll(client, method, ids, query.trim(), count));
                return normalize(raws);
            } catch (Exception e) {
                log.debug("kb_search 调用 {} 失败: {}", method.getName(), e.getMessage());
            }
        }
        return List.of();
    }

    /** 未显式指定 kbIds 时，用当前工作区（含项目级绑定）启用的知识库 */
    private List<String> boundKbIds(Long workspaceId, Long projectId) {
        List<String> ids = new ArrayList<>();
        try {
            for (KbBinding binding : bindingRepository.findByWorkspaceIdAndEnabledTrue(workspaceId)) {
                boolean scopeOk = binding.getProjectId() == null
                        || (projectId != null && binding.getProjectId().equals(projectId));
                if (scopeOk && binding.getKbId() != null && !ids.contains(binding.getKbId())) {
                    ids.add(binding.getKbId());
                }
            }
        } catch (Exception e) {
            log.debug("读取知识库绑定失败: {}", e.getMessage());
        }
        return ids;
    }

    private Object findClient() {
        for (String beanName : CLIENT_BEAN_NAMES) {
            try {
                if (applicationContext.containsBean(beanName)) {
                    return applicationContext.getBean(beanName);
                }
            } catch (Exception ignored) {
                // 继续按类型找
            }
        }
        for (String className : CLIENT_CLASS_NAMES) {
            try {
                Class<?> type = Class.forName(className);
                String[] names = applicationContext.getBeanNamesForType(type);
                if (names.length > 0) {
                    return applicationContext.getBean(names[0]);
                }
            } catch (Throwable ignored) {
                // 该适配器未部署，继续下一个候选
            }
        }
        return null;
    }

    private List<Method> candidates(Class<?> type) {
        List<Method> methods = new ArrayList<>();
        for (Method method : type.getMethods()) {
            if (!SEARCH_METHOD_NAMES.contains(method.getName())) {
                continue;
            }
            int count = method.getParameterCount();
            if (count < 1 || count > 4) {
                continue;
            }
            if (method.getReturnType() == void.class) {
                continue;
            }
            methods.add(method);
        }
        // 参数越多越接近完整签名，优先尝试
        methods.sort(Comparator.comparingInt(Method::getParameterCount).reversed());
        return methods;
    }

    private List<Object> invokeAll(Object client, Method method, List<String> ids, String query, int count)
            throws Exception {
        Class<?>[] types = method.getParameterTypes();
        boolean hasCollection = false;
        for (Class<?> type : types) {
            if (Collection.class.isAssignableFrom(type)
                    || (type.isArray() && type.getComponentType() == String.class)) {
                hasCollection = true;
                break;
            }
        }
        List<Object> out = new ArrayList<>();
        if (hasCollection) {
            Object raw = method.invoke(client, bindCollection(types, ids, query, count));
            if (raw != null) {
                out.add(raw);
            }
            return out;
        }
        // 只有单库签名时，逐个知识库检索；kbId 与 query 的顺序因实现而异，交换后再试一次
        for (String id : ids) {
            Object raw;
            try {
                raw = method.invoke(client, bindSingle(types, id, query, count, false));
            } catch (Exception first) {
                raw = method.invoke(client, bindSingle(types, id, query, count, true));
            }
            if (raw != null) {
                out.add(raw);
            }
        }
        return out;
    }

    private Object[] bindCollection(Class<?>[] types, List<String> ids, String query, int count) {
        Object[] args = new Object[types.length];
        boolean queryUsed = false;
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i];
            if (Collection.class.isAssignableFrom(type)) {
                args[i] = ids;
            } else if (type.isArray() && type.getComponentType() == String.class) {
                args[i] = ids.toArray(new String[0]);
            } else if (type == int.class || type == Integer.class) {
                args[i] = count;
            } else if (type == long.class || type == Long.class) {
                args[i] = (long) count;
            } else if (type == String.class) {
                args[i] = queryUsed ? null : query;
                queryUsed = true;
            } else if (type == boolean.class || type == Boolean.class) {
                args[i] = false;
            } else {
                throw new IllegalArgumentException("无法绑定的参数类型: " + type.getName());
            }
        }
        return args;
    }

    private Object[] bindSingle(Class<?>[] types, String kbId, String query, int count, boolean swapped) {
        Object[] args = new Object[types.length];
        int stringIndex = 0;
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i];
            if (type == String.class) {
                if (stringIndex == 0) {
                    args[i] = swapped ? query : kbId;
                } else {
                    args[i] = swapped ? kbId : query;
                }
                stringIndex++;
            } else if (type == int.class || type == Integer.class) {
                args[i] = count;
            } else if (type == long.class || type == Long.class) {
                args[i] = (long) count;
            } else if (type == boolean.class || type == Boolean.class) {
                args[i] = false;
            } else if (Collection.class.isAssignableFrom(type)) {
                args[i] = List.of(kbId);
            } else {
                throw new IllegalArgumentException("无法绑定的参数类型: " + type.getName());
            }
        }
        return args;
    }

    /** 适配层返回值形态未知：可能是 List、{data:{results:[]}}、单个对象，统一成 List<Map> */
    private List<Map<String, Object>> normalize(List<Object> raws) {
        List<Map<String, Object>> results = new ArrayList<>();
        for (Object raw : raws) {
            Object data = raw;
            if (data instanceof Map<?, ?> map) {
                if (map.get("data") != null) {
                    data = map.get("data");
                }
                if (data instanceof Map<?, ?> inner && inner.get("results") != null) {
                    data = inner.get("results");
                }
            }
            if (data instanceof Collection<?> collection) {
                for (Object item : collection) {
                    addItem(results, item);
                }
            } else {
                addItem(results, data);
            }
        }
        return results;
    }

    private void addItem(List<Map<String, Object>> results, Object item) {
        if (item == null) {
            return;
        }
        Map<String, Object> map;
        if (item instanceof Map<?, ?> raw) {
            map = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                map.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        } else {
            try {
                map = objectMapper.convertValue(item, new TypeReference<Map<String, Object>>() {
                });
            } catch (Exception e) {
                return;
            }
        }
        // 兼容不同适配器的字段命名，前端引用卡片统一读 content/documentTitle/score
        if (map.get("content") == null) {
            Object text = map.get("text");
            map.put("content", text != null ? text : map.get("chunk"));
        }
        if (map.get("documentTitle") == null) {
            Object title = map.get("title");
            map.put("documentTitle", title != null ? title : map.get("documentName"));
        }
        if (map.get("score") == null) {
            map.put("score", 0);
        }
        results.add(map);
    }

    private List<String> distinct(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            if (id != null && !id.isBlank() && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }
}
