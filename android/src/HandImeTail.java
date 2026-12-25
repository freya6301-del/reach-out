package org.example.reachout;

/** Main thread only. Never exempts host, status bar, screen or lock checks. */
final class HandImeTail {
    private long deadline;
    void close(long now,boolean visible){deadline=visible?now+1000:0;}
    boolean blocked(long now,boolean visible,boolean own){
        if(!visible||own){deadline=0;return false;}
        return now>=deadline;
    }
}
