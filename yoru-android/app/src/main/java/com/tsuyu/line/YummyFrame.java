package com.tsuyu.line;

import android.net.Uri;
import android.text.TextUtils;
import org.json.JSONObject;

final class YummyFrame {
    static final String BASE = Src.u(238);

    private YummyFrame() {}

    static String html(String url, String nonce, int startSeconds, double episode) {
        if (url == null || url.trim().isEmpty()) return "";
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        String authority = uri.getAuthority();
        if (scheme == null || authority == null) return "";

        String origin = scheme + "://" + authority;
        int seekSeconds = Math.max(0, startSeconds);
        double selectedEpisode = Double.isFinite(episode) && episode > 0 ? episode : 1;
        String apiKey = JSONObject.quote(Src.u(239));
        String episodeKey = JSONObject.quote(Src.u(240));
        String durationKey = JSONObject.quote(Src.u(241));
        String timeKey = JSONObject.quote(Src.u(242));
        String playKey = JSONObject.quote(Src.u(243));
        String startedKey = JSONObject.quote(Src.u(244));
        String pauseKey = JSONObject.quote(Src.u(245));
        String endedKey = JSONObject.quote(Src.u(246));

        StringBuilder script = new StringBuilder(3200);
        script.append("(function(){")
                .append("var f=document.getElementById('tsuyu_frame'),secret=")
                .append(JSONObject.quote(nonce == null ? "" : nonce))
                .append(",origin=").append(JSONObject.quote(origin))
                .append(",time=0,duration=0,active=false,seek=").append(seekSeconds)
                .append(",requestedEpisode=").append(selectedEpisode)
                .append(",seen=Object.create(null);")
                .append("function send(x){try{x.n=secret;YoruPlayback.onEvent(JSON.stringify(x));}catch(e){}}")
                .append("function sniff(u){try{if(!u)return;u=String(u);var lower=u.toLowerCase();if(!(lower.indexOf('https://')===0||lower.indexOf('http://')===0||lower.indexOf('//')===0)||seen[u])return;seen[u]=1;send({kind:'url',url:u});}catch(e){}}")
                .append("function command(x){try{f.contentWindow.postMessage({key:").append(apiKey)
                .append(",value:x},origin);}catch(e){}}")
                .append("function report(){send({kind:'time',time:time,duration:duration,playing:active});}")
                .append("function hooks(){")
                .append("try{var of=window.fetch;if(of&&!of.__yoru){var nf=function(i){sniff(typeof i==='string'?i:i&&i.url);return of.apply(this,arguments).then(function(r){sniff(r&&r.url);return r;});};nf.__yoru=1;window.fetch=nf;}}catch(e){}")
                .append("try{var xo=XMLHttpRequest.prototype.open;if(xo&&!xo.__yoru){XMLHttpRequest.prototype.open=function(m,u){sniff(u);this.addEventListener('load',function(){sniff(this.responseURL);});return xo.apply(this,arguments);};XMLHttpRequest.prototype.open.__yoru=1;}}catch(e){}")
                .append("try{var ws=window.WebSocket;if(ws&&!ws.__yoru){window.WebSocket=function(u,p){sniff(u);return p?new ws(u,p):new ws(u);};window.WebSocket.prototype=ws.prototype;window.WebSocket.__yoru=1;}}catch(e){}")
                .append("try{setInterval(function(){var e=performance.getEntriesByType('resource');for(var i=0;i<e.length;i++)sniff(e[i].name);},1200);}catch(e){}")
                .append("}")
                .append("hooks();")
                .append("window.__yoruPause=function(){command({method:'pause'});};")
                .append("window.__yoruPlay=function(){command({method:'play'});};")
                .append("window.__yoruSeek=function(delta){try{var next=Math.max(0,time+Number(delta||0));command({method:'seek',seconds:next});}catch(e){}};")
                .append("f.addEventListener('load',function(){send({kind:'episode',episode:requestedEpisode});send({kind:'ready'});sniff(f.src);command({method:'play'});});")
                .append("window.addEventListener('message',function(e){")
                .append("if(e.source!==f.contentWindow||e.origin!==origin||!e.data||typeof e.data!=='object')return;")
                .append("try{sniff(e.data.url||e.data.src||e.data.file);}catch(x){}")
                .append("var k=e.data.key,v=e.data.value;")
                .append("if(v&&typeof v==='object')try{sniff(v.url||v.src||v.file||v.link);}catch(x){}")
                .append("if(k===").append(episodeKey).append("&&v){send({kind:'episode',episode:Number(v.episode),season:Number(v.season)});}")
                .append("else if(k===").append(durationKey).append("){duration=Number(v)||0;report();}")
                .append("else if(k===").append(timeKey).append("){time=typeof v==='number'?v:Number(v&&v.time)||0;report();}")
                .append("else if(k===").append(playKey).append("||k===").append(startedKey).append("){active=true;send({kind:'state',playing:true});if(seek>3){command({method:'seek',seconds:seek});seek=0;}report();}")
                .append("else if(k===").append(pauseKey).append("){active=false;send({kind:'state',playing:false});report();}")
                .append("else if(k===").append(endedKey).append("){active=false;report();send({kind:'ended'});}")
                .append("});})();");

        return "<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1\"><style>html,body{margin:0;width:100%;height:100%;overflow:hidden;background:#000}iframe{position:fixed;inset:0;width:100%;height:100%;border:0;background:#000}</style></head><body><iframe id=\"tsuyu_frame\" src=\""
                + TextUtils.htmlEncode(url)
                + "\" title=\"Tsuyu\" allow=\"autoplay; fullscreen; picture-in-picture; encrypted-media\" allowfullscreen referrerpolicy=\"no-referrer\" sandbox=\"allow-scripts allow-same-origin allow-forms allow-presentation\"></iframe><script>"
                + script + "</script></body></html>";
    }
}
