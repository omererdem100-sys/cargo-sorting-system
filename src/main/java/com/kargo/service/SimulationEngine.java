package com.kargo.service;

import com.kargo.model.WorkflowJob;
import com.kargo.model.WorkflowJob.Stage;
import java.util.*;

/** Bağımsız zaman tabanlı kontrol; UI timer sadece tick çağırır. */
public final class SimulationEngine {
    private final WorkflowRepository repo;
    private final int gateCapacity;
    private final Map<Long,Double> elapsed = new HashMap<>();
    private List<WorkflowJob> jobs=List.of();
    private double speed=1,releaseTimer=0,gateTimer=0;
    private boolean running;
    public SimulationEngine(WorkflowRepository repo,int gateCapacity) {
        this.repo=repo;this.gateCapacity=gateCapacity;reload();
    }
    public boolean running(){return running;}
    public void start(){running=true;}
    public void pause(){running=false;}
    public void setSpeed(double v){if(v<0.5||v>3)throw new IllegalArgumentException();speed=v;}
    public List<WorkflowJob> jobs(){return jobs;}
    public void reload(){
        jobs=repo.activeJobs();
        Set<Long> live=new HashSet<>();
        for(WorkflowJob j:jobs)if(j.stage().moving())live.add(j.id());
        elapsed.keySet().retainAll(live);
    }
    public double progress(WorkflowJob j){
        return j.stage().moving()?Math.min(1,elapsed.getOrDefault(j.id(),0.0)/duration(j.stage())):0;
    }
    private static double duration(Stage s){return switch(s){case SCANNING->650;case MEASURING->650;case CONVEYOR->1800;default->1;};}
    /** Returns true when a persistent transition occurred. */
    public boolean tick(double realMillis){
        if(!running)return false;
        double dt=Math.max(0,Math.min(realMillis,250))*speed;
        releaseTimer+=dt;gateTimer+=dt;
        boolean changed=false;
        List<WorkflowJob> current=List.copyOf(jobs);
        for(WorkflowJob j:current)if(j.stage().moving()){
            double n=elapsed.getOrDefault(j.id(),0.0)+dt;
            elapsed.put(j.id(),n);
            if(n>=duration(j.stage())){
                switch(j.stage()){
                    case SCANNING->repo.advance(j.id(),Stage.SCANNING,Stage.MEASURING);
                    case MEASURING->repo.advance(j.id(),Stage.MEASURING,Stage.CONVEYOR);
                    case CONVEYOR->repo.complete(j.id(),gateCapacity);
                    default->{}
                }
                elapsed.remove(j.id());changed=true;
            }
        }
        if(gateTimer>=500){
            gateTimer=0;
            for(WorkflowJob j:current)if(j.stage()==Stage.WAIT_GATE){
                Stage result=repo.complete(j.id(),gateCapacity);
                if(result!=Stage.WAIT_GATE)changed=true;
            }
        }
        if(changed)reload();
        long active=jobs.stream().filter(j->j.stage().moving()).count();
        if(releaseTimer>=450&&active<5){
            Optional<WorkflowJob> next=jobs.stream().filter(j->j.stage()==Stage.WAITING).findFirst();
            if(next.isPresent()){
                repo.advance(next.get().id(),Stage.WAITING,Stage.SCANNING);
                elapsed.remove(next.get().id());releaseTimer=0;changed=true;reload();
            }else releaseTimer=450;
        }
        return changed;
    }
}
