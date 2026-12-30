package com.kargo.service;

import com.kargo.model.City;
import com.kargo.model.WorkflowJob;
import com.kargo.model.WorkflowJob.Stage;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SimulationEngineTest {
    private static final class MemoryRepo implements WorkflowRepository {
        final Map<Long,WorkflowJob> jobs=new LinkedHashMap<>();
        final List<Long> completed=new ArrayList<>();
        int gateCount;
        MemoryRepo(int count){for(long i=1;i<=count;i++)jobs.put(i,make(i,Stage.WAITING));}
        private WorkflowJob make(long id,Stage stage){return new WorkflowJob(id,"B-"+id,City.ANKARA,1,2,3,4,stage,"",0,0,"test",0);}
        public List<WorkflowJob> activeJobs(){return jobs.values().stream().filter(j->!j.stage().finished()).toList();}
        public void advance(long id,Stage expected,Stage next){assertEquals(expected,jobs.get(id).stage());jobs.put(id,make(id,next));}
        public Stage complete(long id,int cap){
            if(gateCount>=cap){jobs.put(id,make(id,Stage.WAIT_GATE));return Stage.WAIT_GATE;}
            gateCount++;completed.add(id);jobs.put(id,make(id,Stage.SORTED));return Stage.SORTED;
        }
    }
    @Test void multipleParcelsPauseAndGateWait(){
        MemoryRepo repo=new MemoryRepo(8);
        SimulationEngine engine=new SimulationEngine(repo,1);
        assertFalse(engine.tick(250));assertEquals(Stage.WAITING,repo.jobs.get(1L).stage());
        engine.start();
        for(int i=0;i<30;i++){
            engine.tick(100);
            assertTrue(engine.jobs().stream().filter(j->j.stage().moving()).count()<=5);
        }
        assertTrue(engine.jobs().stream().filter(j->j.stage().moving()).count()>1);
        engine.pause();List<WorkflowJob> before=engine.jobs();
        for(int i=0;i<100;i++)assertFalse(engine.tick(100));
        assertEquals(before,engine.jobs());
        engine.start();engine.setSpeed(3);
        for(int i=0;i<100;i++)engine.tick(100);
        assertEquals(List.of(1L),repo.completed);
        assertEquals(7,engine.jobs().size());
        assertTrue(engine.jobs().stream().allMatch(j->j.stage()==Stage.WAIT_GATE));
        for(int i=2;i<=8;i++){repo.gateCount=0;for(int j=0;j<10;j++)engine.tick(100);assertEquals((long)i,repo.completed.get(i-1).longValue());}
        assertTrue(engine.jobs().isEmpty());
    }
}
