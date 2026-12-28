"""Protect the dictionary vertical slice's required documentation anchors."""

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "lucidx-services/lucidx-system/src/main/java/com/lucidx/system"
JAVADOC = re.compile(r"/\*\*(.*?)\*/", re.DOTALL)
REQUIRED_DOCS = {
    "adapter/web/DictTypeController.java": [
        ("public class DictTypeController", "共享数据集"),
        ("public R<List<DictTypeVO>> tree(", "system:dict:list"),
        ("public R<Void> delete(", "不透明修订令牌"),
    ],
    "app/service/DictTypeCommandService.java": [
        ("public interface DictTypeCommandService", "所有写操作仅允许平台租户"),
        ("void delete(long id, @Nullable String expectedRevision);", "物理删除"),
    ],
    "app/service/DictTypeQueryService.java": [
        ("List<DictTypeVO> tree(String keyword, String status);", "按关键字和状态查询字典类型"),
    ],
    "app/service/impl/DictTypeCommandServiceImpl.java": [
        ("public class DictTypeCommandServiceImpl", "版本校验与删除前置检查在同一事务内完成"),
    ],
    "domain/model/entity/DictType.java": [
        ("public DictType updateProfile(", "类型编码、系统内置标记和状态保持不变"),
        ("public DictType changeStatus(", "状态仅接受"),
    ],
    "domain/gateway/DictTypeGateway.java": [
        ("public interface DictTypeGateway", "不得附加租户条件"),
        ("Optional<DictType> findForUpdate(", "即使未提供修订令牌也必须加锁"),
        ("List<DictType> lockForItems(", "共享锁"),
        ("void deleteById(", "物理删除"),
    ],
    "infrastructure/gateway/impl/DictTypeGatewayImpl.java": [
        ("public Optional<DictType> findForUpdate(", "排他行锁"),
        ("public List<DictType> lockForItems(", "共享行锁"),
        ("public void update(", "显式更新"),
    ],
    "infrastructure/mapper/DictTypeMapper.java": [
        ("public interface DictTypeMapper", "租户忽略清单必须与数据库迁移保持一致"),
    ],
}


def javadoc_before(text: str, declaration: str) -> str | None:
    position = text.find(declaration)
    if position < 0:
        return None
    blocks = list(JAVADOC.finditer(text, 0, position))
    if not blocks:
        return None
    block = blocks[-1]
    between = text[block.end() : position]
    if re.search(r";|\b(?:class|interface|enum|record)\s+\w+", between):
        return None
    return block.group(1)


class DictReadabilityTest(unittest.TestCase):
    def test_required_documentation_anchors_remain_attached(self):
        for relative, requirements in REQUIRED_DOCS.items():
            path = SOURCE / relative
            self.assertTrue(path.is_file(), f"missing pilot file: {relative}")
            content = path.read_text(encoding="utf-8")
            for declaration, anchor in requirements:
                with self.subTest(file=relative, declaration=declaration, anchor=anchor):
                    javadoc = javadoc_before(content, declaration)
                    self.assertIsNotNone(javadoc, f"missing attached Javadoc: {declaration}")
                    self.assertIn(anchor, javadoc)

    def test_detached_javadoc_is_not_accepted(self):
        text = "/** detached */ class Other {} class Target {}"
        self.assertIsNone(javadoc_before(text, "class Target"))


if __name__ == "__main__":
    unittest.main()
