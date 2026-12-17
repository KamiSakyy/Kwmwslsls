package com.tsuyu.line;

final class Src {
    private Src(){}
    private static volatile String[] cache;
    public static String u(int id){
        String[] t=cache;
        if(t==null){synchronized(Src.class){t=cache;if(t==null){t=load();cache=t;}}}
        return (t!=null&&id>=0&&id<t.length&&t[id]!=null)?t[id]:"";
    }
    private static String[] load(){try{return ImgProc.table();}catch(Throwable e){return new String[0];}}
}
