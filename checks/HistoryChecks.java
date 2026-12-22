package com.reclaimedmarket.alerts;
import java.nio.file.*;
public class HistoryChecks {
    public static void main(String[] args)throws Exception{
        String id="12345678-1234-1234-1234-123456789abc";
        assert ItemHistory.normalize(id.replace("-","").toUpperCase()).equals(id);
        for(String bad:new String[]{"0".repeat(32),"","1-2",id+"/sold",id+"?token=1"})assert ItemHistory.normalize(bad).isEmpty();
        String sale="{\"uuid\":\""+id+"\",\"timestamp\":\"2026-12-21T22:43:22\"}";
        assert ItemHistory.summary("["+sale+","+sale+"]").contains("1 sale |");
        assert ItemHistory.summary("["+sale+","+sale.replace("9abc","9abd")+"]").contains("Review");
        assert ItemHistory.summary("[]").contains("unknown");
        try{ItemHistory.summary("[{}]");throw new AssertionError();}catch(RuntimeException expected){}
        for(String path:args)System.out.println(path+" "+ItemHistory.summary(Files.readString(Path.of(path))));
        System.out.println("History checks passed");
    }
}
