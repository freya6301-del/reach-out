package org.example.reachout;

import java.util.Locale;

/** Pure policy; package choices are local. Never treat a match as proof of page contents. */
final class HandPolicy {
    static boolean blockedByInsets(String pkg,boolean ime,boolean statusVisible){
        return ime||!statusVisible;
    }
    static boolean candidate(String pkg,String screen,long age){
        if(pkg==null||pkg.isEmpty()||screen==null||screen.isEmpty()||age<0)return false;
        String s=(pkg+"."+screen).toLowerCase(Locale.ROOT);
        for(String marker:new String[]{"pay","cashier","bank","wallet","trade","checkout","order","password","passwd","login","verify","auth","secure","fingerprint","camera","capture","scan","game","call","voip","fullscreen","landscape","player","webview","browser","miniapp","appbrand","permission","credential","keyguard","redpacket","remittance","account","transaction","transfer","pinentry"})
            if(s.contains(marker))return false;
        return true;
    }
}
