import com.muostafa.bothost.engine.*;
import java.io.*;
public class U {
  public static void main(String[] a) throws Exception {
    System.out.println(NetUtil.hash("MD5","hello")+" "+NetUtil.hash("SHA-256","hello").substring(0,16));
    System.out.println(NetUtil.b64enc("héllo".getBytes("UTF-8"),false)+" "+NetUtil.b64dec("aMOpbGxv",false));
    try { NetUtil.b64dec("a!bc",false);} catch(Exception e){System.out.println("bad b64: "+e.getMessage());}
    System.out.println(NetUtil.unifiedDiff("a\nb\nc\nd\ne\nf\ng\nh","a\nb\nX\nd\ne\nf\ng\nh\ni","Text 1","Text 2"));
    System.out.println(NetUtil.regexFind("\\d+","a12b345",1000).replace('\u0002','|').replace('\u0001',','));
    System.out.println(NetUtil.regexFind("(a+)+$","aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaab",300));
    System.out.println(NetUtil.ipInfo("8.8.8.8").replace('\n',' ')+" | "+NetUtil.ipInfo("192.168.1.1").replace('\n',' ')+" | "+NetUtil.ipInfo("::1").replace('\n',' ')+" | "+NetUtil.ipInfo("abc"));
    for (String h : new String[]{"example.com","localhost","127.0.0.1","10.0.0.5","169.254.169.254"}) { try { NetUtil.checkPublicUrl("http://"+h+"/"); System.out.println(h+" -> allowed"); } catch(Exception e){ System.out.println(h+" -> "+e.getMessage()); } }
    byte[] png = NetUtil.qrPng("https://example.com"); System.out.println("png "+png.length+" magic "+(png[1]=='P')); new FileOutputStream("/tmp/qr.png").write(png);
    System.out.println(NetUtil.sslInfo("example.com",8000).replace('\n','|'));
    System.out.println(Lint.explainSyntax("import os\nimport re\n","x",1));
    System.out.println(Lint.explainSyntax("const a = await foo();","x",1));
    System.out.println(Lint.explainRuntime("ReferenceError","\"require\" is not defined.",3));
    System.out.println(BotRunner.checkSyntax("import os\nprint('a')")); System.out.println(BotRunner.checkSyntax("log(1);")+" (null=ok)");
    System.out.println(BotRunner.checkSyntax("async function f(){ await x; }"));
  }
}
