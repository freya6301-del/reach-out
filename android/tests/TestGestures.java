package org.example.reachout.silver;
public class TestGestures {
    public static void main(String[] args){
        Gestures g=new Gestures();
        g.start(0,0,0);assert "poke".equals(g.kind(100));assert "press".equals(g.kind(500));
        g.span(30);g.span(35);assert "pinch".equals(g.kind(300));
        g.start(0,0,0);g.move(60,0);assert "pull".equals(g.kind(400));
        g.move(0,0);g.move(60,0);assert "scrub".equals(g.kind(500));assert g.heat()>0;
        g.start(0,0,0);g.move(20,0);g.move(20,20);g.move(0,20);g.move(0,0);
        assert "hold".equals(g.kind(500));
        Gestures.Pocket q=new Gestures.Pocket();
        q.add("poke","1");q.add("poke","2");q.add("busy","3");
        assert "1".equals(q.take("poke"));assert q.delay()==7000;
        assert "2".equals(q.take("poke"));assert q.delay()==2500;
        assert q.take("poke")==null;q.clear();assert q.take("busy")==null;
        System.out.println("PASS gestures, heat, FIFO, delays, reset");
    }
}
