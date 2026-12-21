export interface DecisionNode {
  id: string;
  kind: 'IF' | 'RETURN';
  field: string;
  operator: string;
  value: string;
  yes: string;
  no: string;
  result: string;
}

const id = '[a-z][a-z0-9_]{0,23}';
const decimal = '-?(?:0|[1-9][0-9]{0,11})(?:\\.[0-9]{1,4})?';
const branch = new RegExp(
  `^(${id}) IF (amount|quantity|score) (>=|<=|==|!=|>|<) (${decimal}) THEN (${id}) ELSE (${id})$`,
);
const end = new RegExp(`^(${id}) RETURN ([\\p{L}\\p{N}_-]{1,32})$`, 'u');

export function newNode(name: string): DecisionNode {
  return {
    id: name,
    kind: 'RETURN',
    field: 'amount',
    operator: '>=',
    value: '0',
    yes: '',
    no: '',
    result: '复核',
  };
}

function readNode(line: string, number: number): DecisionNode {
  const condition = branch.exec(line);
  if (condition) {
    const [, name, field, operator, value, yes, no] = condition;
    return {
      ...newNode(name!),
      kind: 'IF',
      field: field!,
      operator: operator!,
      value: value!,
      yes: yes!,
      no: no!,
    };
  }

  const terminal = end.exec(line);
  if (terminal) {
    return { ...newNode(terminal[1]!), result: terminal[2]! };
  }

  throw new Error(`第 ${number} 行语法有误，请检查节点名、条件或结果标签`);
}

function validateLinks(nodes: Map<string, DecisionNode>) {
  const active = new Set<string>();
  const visited = new Set<string>();

  function visit(name: string) {
    const node = nodes.get(name);
    if (!node) {
      throw new Error(`找不到节点 ${name}`);
    }
    if (active.has(name)) {
      throw new Error(`节点 ${name} 形成循环`);
    }
    if (visited.has(name)) {
      return;
    }

    active.add(name);
    if (node.kind === 'IF') {
      visit(node.yes);
      visit(node.no);
    }
    active.delete(name);
    visited.add(name);
  }

  visit('start');
  if (visited.size !== nodes.size) {
    throw new Error('存在从 start 无法到达的节点');
  }
}

export function parseGraph(source: string) {
  if (!source.trim() || source.length > 4096) {
    throw new Error('请输入 1 至 4096 个字符的规则');
  }

  const nodes = new Map<string, DecisionNode>();
  for (const [index, raw] of source.split(/\r\n?|\n/).entries()) {
    const line = raw.trim().replace(/[ \t]+/g, ' ');
    if (!line) {
      continue;
    }
    const node = readNode(line, index + 1);
    if (nodes.has(node.id) || nodes.size >= 32) {
      throw new Error(`第 ${index + 1} 行节点重复或超过 32 个节点`);
    }
    nodes.set(node.id, node);
  }
  validateLinks(nodes);
  return [...nodes.values()];
}

export function describeGraph(nodes: DecisionNode[]) {
  return nodes
    .map((node) => {
      if (node.kind === 'RETURN') {
        return `${node.id} RETURN ${node.result}`;
      }
      const condition = `${node.field} ${node.operator} ${node.value}`;
      return `${node.id} IF ${condition} THEN ${node.yes} ELSE ${node.no}`;
    })
    .join('\n');
}
