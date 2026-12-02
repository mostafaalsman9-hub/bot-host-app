import com.muostafa.bothost.engine.*;
import com.sun.net.httpserver.*;
import java.io.*; import java.net.*;
public class EngineTest {
  public static void main(String[] a) throws Exception {
    HttpServer s = HttpServer.create(new InetSocketAddress(18080), 0);
    final int[] polls = {0};
    s.createContext("/", ex -> {
      String path = ex.getRequestURI().getPath(); String body = new String(ex.getRequestBody().readAllBytes(), "UTF-8");
      String out;
      if (path.endsWith("/getMe")) out = "{\"ok\":true,\"result\":{\"username\":\"testbot\"}}";
      else if (path.endsWith("/getUpdates")) { polls[0]++; out = polls[0]==1 ? "{\"ok\":true,\"result\":[{\"update_id\":5,\"message\":{\"chat\":{\"id\":42},\"from\":{\"first_name\":\"م\"},\"text\":\"/start hi\"}},{\"update_id\":6,\"message\":{\"chat\":{\"id\":42},\"text\":\"مرحبا\"}}]}" : "{\"ok\":true,\"result\":[]}"; if (polls[0]>1) try{Thread.sleep(300);}catch(Exception e){} }
      else if (path.endsWith("/sendMessage")) { System.out.println("SERVER GOT sendMessage: " + body); out = "{\"ok\":true,\"result\":{}}"; }
      else out = "hello";
      byte[] b = out.getBytes("UTF-8"); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
    });
    s.start();
    String prelude = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])), "UTF-8");
    prelude = prelude.replace("https://api.telegram.org/bot", "http://127.0.0.1:18080/bot");
    File d = new File("/tmp/bt/" + System.nanoTime()); d.mkdirs();
    String code1 = "tg.run({commands:{start:function(c){c.reply('أهلا '+c.from.first_name+' '+c.args.join(','));}}, message:function(c){c.reply('صدى: '+c.text); store.set('n',(store.get('n',0))+1); log('n=',store.get('n'));}});";
    BotRunner r = new BotRunner("t1","t1",code1,"{\"token\":\"X\"}",prelude,d,null,null);
    r.start(); Thread.sleep(2500);
    System.out.println("alive="+r.isAlive()+" status="+r.status);
    r.stop(); Thread.sleep(800); System.out.println("after stop alive="+r.isAlive()+" status="+r.status);
    // tight loop stop + catch-by-script test
    BotRunner r2 = new BotRunner("t2","t2","try{ while(true){} }catch(e){ log('CAUGHT STOP'); sleep(1000000); }",null,prelude,new File(d,"b"),null,null);
    r2.start(); Thread.sleep(500); r2.stop(); Thread.sleep(800); System.out.println("tight loop alive="+r2.isAlive()+" status="+r2.status);
    // error restart
    BotRunner r3 = new BotRunner("t3","t3","log(http.get('http://127.0.0.1:18080/x').text); throw new Error('boom');",null,prelude,new File(d,"c"),null,null);
    r3.start(); Thread.sleep(1500); System.out.println("r3 status="+r3.status+" restarts="+r3.restarts); r3.stop(); Thread.sleep(500);
    // blocked in http then stop (server that hangs)
    BotRunner r4 = new BotRunner("t4","t4","loop(function(){ var x=http.get('http://10.255.255.1/',{timeout:60000}); },1000);",null,prelude,new File(d,"e"),null,null);
    r4.start(); Thread.sleep(800); r4.stop(); Thread.sleep(1500); System.out.println("r4 alive="+r4.isAlive());
    for (BotRunner x : new BotRunner[]{r,r2,r3}) { System.out.println("--- "+x.id); for (String l : x.log.since(0)) System.out.println(l); }
    System.exit(0);
  }
}
