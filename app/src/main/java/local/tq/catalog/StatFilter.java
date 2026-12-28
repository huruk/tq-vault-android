package local.tq.catalog;

import java.util.*;
import java.util.regex.*;

final class StatFilter {
    static final Pattern VALUE=Pattern.compile("^([+-]?\\d+(?:\\.\\d+)?)(?:–\\d+(?:\\.\\d+)?)?(%?)\\s+(.+)$");
    static final Pattern RULE=Pattern.compile("^([^<>=]+?)\\s*(>=|<=|=|>|<|≥|≤)\\s*([+-]?\\d+(?:\\.\\d+)?)(%?)$");
    static void add(Map<String,Double> values,String line){
        add(values,line,false);
    }
    static void add(Map<String,Double> values,String line,boolean pet){
        Matcher m=VALUE.matcher(line.toLowerCase(Locale.ROOT));
        if(!m.matches())return;
        String key=m.group(3).replaceFirst("^to ","")+m.group(2);
        values.merge((pet?"pet:":"")+key,Double.parseDouble(m.group(1)),Double::sum);
    }
    final ArrayList<Matcher> rules=new ArrayList<>();
    StatFilter(String text){
        if(text.isEmpty())return;
        for(String part:text.split("[,;]",-1)){
            Matcher m=RULE.matcher(part.trim().toLowerCase(Locale.ROOT));
            if(!m.matches()||m.group(1).trim().isEmpty())throw new IllegalArgumentException();
            rules.add(m);
        }
    }
    boolean matches(Map<String,Double> values){
        outer:for(Matcher rule:rules){
            String term=rule.group(1).trim();
            boolean pet=term.matches("pets?\\s+.+");
            if(pet)term=term.replaceFirst("^pets?\\s+","");
            double limit=Double.parseDouble(rule.group(3));
            for(Map.Entry<String,Double> e:values.entrySet()){
                if(e.getKey().startsWith("pet:")!=pet)continue;
                String name=pet?e.getKey().substring(4):e.getKey();
                if(!name.contains(term)||(!rule.group(4).isEmpty()&&!e.getKey().endsWith("%")))continue;
                double n=e.getValue();
                switch(rule.group(2)){
                    case ">":if(n>limit)continue outer;break;
                    case "<":if(n<limit)continue outer;break;
                    case "=":if(Math.abs(n-limit)<1e-6)continue outer;break;
                    case "≥":case ">=":if(n>=limit)continue outer;break;
                    default:if(n<=limit)continue outer;
                }
            }
            return false;
        }
        return true;
    }
}
