package org.example.reachout;

import java.net.URI;

final class Endpoint {
    static String parse(String raw){
        URI u=URI.create(raw.trim());
        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||
           u.getRawQuery()!=null||u.getRawFragment()!=null||u.getPort()>65535||
           !u.getRawPath().matches("(/[A-Za-z0-9_-]+)*/hand/?"))throw new IllegalArgumentException();
        return u.toASCIIString().replaceFirst("/$","");
    }
}
