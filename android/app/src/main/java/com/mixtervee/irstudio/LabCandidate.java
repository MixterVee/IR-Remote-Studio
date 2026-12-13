package com.mixtervee.irstudio;

import java.util.*;

/** Candidate test results are explicit human observations, never inferred from a USB ACK. */
final class LabCandidate {
    static final int UNTESTED=0,WORKS=1,FAILS=2;
    final RemoteDatabase.Entry entry;
    final String raw;
    final IrplusCodec.Remote remote;
    final int[] results;
    LabCandidate(RemoteDatabase.Entry entry,String raw){
        this.entry=entry;this.raw=raw;this.remote=RemoteDatabase.decode(entry,raw);
        this.results=new int[remote.items.size()];
    }
    boolean testable(int index){return index>=0&&index<results.length&&!remote.items.get(index).space&&!remote.items.get(index).prontoHex.isEmpty();}
    int testableCount(){int n=0;for(int i=0;i<results.length;i++)if(testable(i))n++;return n;}
    int count(int status){int n=0;for(int i=0;i<results.length;i++)if(testable(i)&&results[i]==status)n++;return n;}
    void mark(int index,int result){if(testable(index)&&result>=UNTESTED&&result<=FAILS)results[index]=result;}
    static String signature(IrplusCodec.Remote remote){
        List<String> parts=new ArrayList<>();
        for(IrplusCodec.Item item:remote.items){
            if(item.space||item.prontoHex.isEmpty())continue;
            String label=item.label.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
            String signal=item.prontoHex.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+"," ");
            parts.add(label.length()+":"+label+":"+signal);
        }
        Collections.sort(parts);return String.join("\n",parts);
    }
}
