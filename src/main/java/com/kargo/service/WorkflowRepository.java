package com.kargo.service;

import com.kargo.model.WorkflowJob;
import java.util.List;

public interface WorkflowRepository {
    List<WorkflowJob> activeJobs();
    void advance(long id,WorkflowJob.Stage expected,WorkflowJob.Stage next);
    WorkflowJob.Stage complete(long id,int gateCapacity);
}
