package org.example.reachout;

public final class TestPolicy {
    public static void main(String[] args){
        String good="https://example.org/demo/hand";
        assert Endpoint.parse(good+"/").equals(good);
        for(String url:new String[]{"http://example.org/hand","https://example.org","https://example.org/hand?key=x","https://u@example.org/hand","https://example.org/../hand"}){
            try{Endpoint.parse(url);throw new AssertionError(url);}catch(IllegalArgumentException expected){}
        }
        HandForeground f=new HandForeground();
        String a="org.example.reader",p="Reader";
        f.accept(1,a,p,10);f.accept(2,a,p,11);f.accept(1,a,p,12);f.accept(23,a,p,13);
        assert a.equals(f.eligible(120100));
        f.accept(17,null,null,120101);assert f.eligible(120102)==null;
        for(String page:new String[]{"PaymentActivity","Password","Login","Wallet","Camera","WebView","Verify","FullScreen","CallActivity","PinEntry"})
            assert !HandPolicy.candidate(a,page,0);
        assert !HandPolicy.candidate(a,null,0);
        assert HandPolicy.blockedByInsets(a,true,true)&&HandPolicy.blockedByInsets(a,false,false);
        HandImeTail ime=new HandImeTail();ime.close(10,true);
        assert !ime.blocked(330,true,false)&&!ime.blocked(350,false,false)&&ime.blocked(380,true,false);
        ime.close(400,true);assert ime.blocked(1400,true,false);
        System.out.println("PASS endpoint, foreground, sensitive screens, keyboard timeout");
    }
}
