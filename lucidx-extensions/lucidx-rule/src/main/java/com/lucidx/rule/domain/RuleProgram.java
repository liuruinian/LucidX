package com.lucidx.rule.domain;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.lucidx.common.core.ServiceException;

/** 有限的无环决策图。规则只能比较数字和返回短标签，没有函数、反射、脚本或数据库调用。 */
public final class RuleProgram {
    private static final int MAX_NODES = 32;

    private static final Set<String> INPUTS = Set.of("amount", "quantity", "score");

    private static final String ID = "[a-z][a-z0-9_]{0,23}";

    private static final String DECIMAL = "-?(?:0|[1-9][0-9]{0,11})(?:\\.[0-9]{1,4})?";

    private static final Pattern BRANCH = Pattern.compile(
        "(" + ID + ") IF (amount|quantity|score) (>=|<=|==|!=|>|<) (" + DECIMAL + ") THEN (" + ID + ") ELSE (" + ID + ")"
    );

    private static final Pattern RESULT = Pattern.compile("(" + ID + ") RETURN ([\\p{L}\\p{N}_-]{1,32})");

    private final Map<String, Node> nodes;

    private RuleProgram(Map<String, Node> nodes) {
        this.nodes = Map.copyOf(nodes);
    }

    public static RuleProgram compile(String source) {
        if (source == null || source.isBlank() || source.length() > 4096) {
            throw ServiceException.paramInvalid("规则文本需要 1 至 4096 个字符");
        }
        Map<String, Node> nodes = new HashMap<>();
        int number = 0;
        for (String line : source.split("\\R")) {
            number++;
            if (line.isBlank()) {
                continue;
            }
            var node = parse(line.strip().replaceAll("[ \\t]+", " "), number);
            if (nodes.size() >= MAX_NODES || nodes.putIfAbsent(node.id(), node) != null) {
                throw ServiceException.paramInvalid("第 " + number + " 行节点重复或超过 32 个节点");
            }
        }

        Set<String> visited = new HashSet<>();
        validate("start", nodes, new HashSet<>(), visited);
        if (visited.size() != nodes.size()) {
            throw ServiceException.paramInvalid("存在无法从 start 到达的节点");
        }
        return new RuleProgram(nodes);
    }

    public Decision evaluate(Map<String, BigDecimal> inputs) {
        if (inputs == null || inputs.size() > INPUTS.size()) {
            throw ServiceException.paramInvalid("参数列表无效");
        }
        for (var input : inputs.entrySet()) {
            BigDecimal value = input.getValue();
            if (input.getKey() == null || !INPUTS.contains(input.getKey()) || value == null
                || value.scale() < 0 || value.scale() > 4 || value.precision() - value.scale() > 12) {
                throw ServiceException.paramInvalid("输入仅限 amount、quantity、score，最多 12 位整数和 4 位小数");
            }
        }

        var path = new ArrayList<String>();
        Node current = nodes.get("start");
        while (current instanceof Branch branch) {
            path.add(current.id());
            var value = inputs.get(branch.field());
            if (value == null) {
                throw ServiceException.paramInvalid("缺少输入 " + branch.field());
            }
            current = nodes.get(branch.next(value));
        }
        path.add(current.id());
        return new Decision(((Result) current).label(), List.copyOf(path));
    }

    private static Node parse(String line, int number) {
        var branch = BRANCH.matcher(line);
        if (branch.matches()) {
            return new Branch(
                branch.group(1),
                branch.group(2),
                branch.group(3),
                new BigDecimal(branch.group(4)),
                branch.group(5),
                branch.group(6)
            );
        }
        var result = RESULT.matcher(line);
        if (result.matches()) {
            return new Result(result.group(1), result.group(2));
        }
        throw ServiceException.paramInvalid("第 " + number + " 行需要 IF 条件或 RETURN 结果");
    }

    private static void validate(String id, Map<String, Node> nodes, Set<String> active, Set<String> visited) {
        if (visited.contains(id)) {
            return;
        }
        Node node = nodes.get(id);
        if (node == null) {
            throw ServiceException.paramInvalid("缺少节点 " + id);
        }
        if (!active.add(id)) {
            throw ServiceException.paramInvalid("规则不能包含循环路径");
        }
        if (node instanceof Branch branch) {
            validate(branch.yes(), nodes, active, visited);
            validate(branch.no(), nodes, active, visited);
        }
        active.remove(id);
        visited.add(id);
    }

    public record Decision(
        String result,
        List<String> path
    ) {
    }

    private sealed interface Node permits Branch, Result {
        String id();
    }

    private record Result(
        String id,
        String label
    ) implements Node {
    }

    private record Branch(
        String id,
        String field,
        String operator,
        BigDecimal threshold,
        String yes,
        String no
    ) implements Node {
        String next(BigDecimal input) {
            int comparison = input.compareTo(threshold);
            boolean matches = switch (operator) {
                case ">" -> comparison > 0;
                case ">=" -> comparison >= 0;
                case "<" -> comparison < 0;
                case "<=" -> comparison <= 0;
                case "==" -> comparison == 0;
                case "!=" -> comparison != 0;
                default -> throw new IllegalStateException("规则操作符未注册");
            };
            return matches ? yes : no;
        }
    }
}
