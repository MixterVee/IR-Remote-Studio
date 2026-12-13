package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
public class LabCandidateTest {
    private static final String HEADER="Filetype: IR signals file\nVersion: 1\n";
    private static final String POWER="name: Power\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: 09 00 00 00\n";
    private static final String HOME="name: Home\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: 10 00 00 00\n";
    private static final String UNKNOWN="name: Unknown\ntype: parsed\nprotocol: Unknown\naddress: 04 00 00 00\ncommand: 10 00 00 00\n";
    private LabCandidate make(String raw){return new LabCandidate(new RemoteDatabase.Entry("TVs/Hisense/Test.ir",true),HEADER+raw);}
    @Test public void resultStatesOnlyForSupportedCommands(){
        LabCandidate c=make(POWER+HOME+UNKNOWN);
        assertEquals(2,c.testableCount());assertEquals(2,c.count(LabCandidate.UNTESTED));
        c.mark(0,LabCandidate.WORKS);c.mark(1,LabCandidate.FAILS);c.mark(2,LabCandidate.WORKS);
        assertEquals(1,c.count(LabCandidate.WORKS));assertEquals(1,c.count(LabCandidate.FAILS));
        c.mark(0,LabCandidate.UNTESTED);assertEquals(1,c.count(LabCandidate.UNTESTED));assertEquals(0,c.count(LabCandidate.WORKS));
    }
    @Test public void duplicateSignatureIgnoresOrderButNotDifferentCodes(){
        assertEquals(LabCandidate.signature(make(POWER+HOME).remote),LabCandidate.signature(make(HOME+POWER).remote));
        assertNotEquals(LabCandidate.signature(make(POWER).remote),LabCandidate.signature(make(HOME).remote));
    }
}
