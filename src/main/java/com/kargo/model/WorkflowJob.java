package com.kargo.model;

public record WorkflowJob(long id,String barcode,City city,double weight,double width,double height,double length,
                          Stage stage,String reason,long submittedAt,long updatedAt,String operator,long shiftId) {
    public enum Stage {
        WAITING("Giriş kuyruğu"), SCANNING("Barkod okuma"), MEASURING("Ölçüm"), CONVEYOR("Konveyör"),
        WAIT_GATE("Kapı bekliyor"), REVIEW("Manuel inceleme"), SORTED("Ayrıştırıldı"), CANCELLED("Reddedildi");
        private final String label;
        Stage(String label){this.label=label;}
        @Override public String toString(){return label;}
        public boolean moving(){return this==SCANNING||this==MEASURING||this==CONVEYOR;}
        public boolean finished(){return this==SORTED||this==CANCELLED;}
    }
}
