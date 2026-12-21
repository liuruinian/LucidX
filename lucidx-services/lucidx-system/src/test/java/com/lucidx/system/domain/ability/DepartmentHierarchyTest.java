package com.lucidx.system.domain.ability;

import java.util.ArrayList;
import java.util.List;

import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.Department;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DepartmentHierarchyTest {
	@Test
	void validForestShouldPass() {
		List<Department> nodes = List.of(node(1, 0, 10, "ACTIVE"), node(2, 1, 10, "ACTIVE"), node(3, 0, 10, "ACTIVE"));
		assertThatCode(() -> DepartmentHierarchy.validate(nodes)).doesNotThrowAnyException();
		assertThat(DepartmentHierarchy.activePath(nodes.get(1), DepartmentHierarchy.index(nodes))).isTrue();
		assertThatCode(() -> DepartmentHierarchy.validate(List.of())).doesNotThrowAnyException();
	}

	@Test
	void cycleMissingParentAndWrongOrganizationShouldFail() {
		assertThatThrownBy(() -> DepartmentHierarchy.validate(List.of(node(1, 2, 10, "ACTIVE"),
				node(2, 1, 10, "ACTIVE"))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("循环");
		assertThatThrownBy(() -> DepartmentHierarchy.validate(List.of(node(1, 9, 10, "ACTIVE"))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("不存在");
		assertThatThrownBy(() -> DepartmentHierarchy.validate(List.of(node(1, 0, 20, "ACTIVE"),
				node(2, 1, 10, "ACTIVE"))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("同一组织");
	}

	@Test
	void excessiveDepthAndDuplicateIdsShouldFail() {
		List<Department> nodes = new ArrayList<Department>();
		for (int id = 1; id <= 65; id++) {
			nodes.add(node(id, id - 1, 10, "ACTIVE"));
		}
		assertThatThrownBy(() -> DepartmentHierarchy.validate(nodes)).isInstanceOf(ServiceException.class)
				.hasMessageContaining("64");
		assertThatThrownBy(() -> DepartmentHierarchy.index(List.of(nodes.getFirst(), nodes.getFirst())))
			.isInstanceOf(ServiceException.class).hasMessageContaining("重复");
	}

	@Test
	void inactiveMissingOrForeignAncestorsShouldNotBeSelectable() {
		Department parent = node(1, 0, 10, "DISABLED");
		Department child = node(2, 1, 10, "ACTIVE");
		assertThat(DepartmentHierarchy.activePath(child, DepartmentHierarchy.index(List.of(parent, child)))).isFalse();
		assertThat(DepartmentHierarchy.activePath(child, DepartmentHierarchy.index(List.of(child)))).isFalse();
		assertThat(DepartmentHierarchy.activePath(child, DepartmentHierarchy
				.index(List.of(node(1, 0, 20, "ACTIVE"), child)))).isFalse();
		assertThat(DepartmentHierarchy.activePath(null, java.util.Map.of())).isFalse();
		List<Department> cycle = List.of(node(1, 2, 10, "ACTIVE"), node(2, 1, 10, "ACTIVE"));
		assertThat(DepartmentHierarchy.activePath(cycle.getFirst(), DepartmentHierarchy.index(cycle))).isFalse();
	}

	private Department node(long id, long parent, long organization, String status) {
		return new Department(id, organization, parent, "DP" + id, "部门" + id, 0, status);
	}
}
