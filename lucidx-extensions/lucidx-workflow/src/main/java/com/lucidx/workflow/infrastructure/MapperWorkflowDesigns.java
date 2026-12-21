package com.lucidx.workflow.infrastructure;

import java.util.List;
import java.util.Optional;

import com.lucidx.workflow.domain.WorkflowDesigns;
import com.lucidx.workflow.infrastructure.mapper.WorkflowMapper;

public class MapperWorkflowDesigns implements WorkflowDesigns {
	private final WorkflowMapper mapper;

	public MapperWorkflowDesigns(WorkflowMapper mapper) {
		this.mapper = mapper;
	}

	@Override
	public boolean activeReviewers(List<Long> reviewers) {
		return this.mapper.countActive(reviewers) == reviewers.size();
	}

	@Override
	public void publish(Design design, long actor) {
		if (this.mapper.insert(design, Long.toString(actor)) != 1) {
			throw new IllegalStateException("流程定义写入失败");
		}
	}

	@Override
	public List<Design> list() {
		return this.mapper.list();
	}

	@Override
	public Optional<String> readable(long id) {
		return Optional.ofNullable(this.mapper.readable(id));
	}

	@Override
	public boolean canStart(long id) {
		return this.mapper.allowed(id) == 1;
	}
}
