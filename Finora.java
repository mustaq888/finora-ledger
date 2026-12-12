import com.sun.net.httpserver.*;
import java.net.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.stream.Collectors;

public class Finora {
    static String url="jdbc:h2:mem:demo;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
    static Properties props=new Properties();
    static Connection connect() throws SQLException {return DriverManager.getConnection(url,props);}
    static void init() throws SQLException {
        try(var c=connect();var s=c.createStatement()){
            s.execute("CREATE TABLE IF NOT EXISTS wallets (owner_id varchar(64) PRIMARY KEY, balance bigint NOT NULL CHECK(balance>=0), savings bigint NOT NULL CHECK(savings>=0))");
            s.execute("CREATE TABLE IF NOT EXISTS entries (seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, owner_id varchar(64) REFERENCES wallets, ref varchar(36), recipient int, amount bigint CHECK(amount>0), posted bigint, UNIQUE(owner_id,ref))");
        }
    }
    static String ledger(String owner,String body) throws Exception {
        try(var c=connect()){
            c.setAutoCommit(false);
            try {
                try(var q=c.prepareStatement("INSERT INTO wallets VALUES (?,3250000,800000) ON CONFLICT DO NOTHING")){
                    q.setString(1,owner);q.executeUpdate();
                }
                long balance, savings;
                try(var q=c.prepareStatement("SELECT balance,savings FROM wallets WHERE owner_id=? FOR UPDATE")){
                    q.setString(1,owner);
                    var row=q.executeQuery();row.next();balance=row.getLong(1);savings=row.getLong(2);
                }
                if(body!=null){
                    if(!body.matches("[0-9a-f-]{36},[0-3],[1-9][0-9]{0,6}"))throw new IllegalArgumentException();
                    var a=body.split(",");
                    String ref=UUID.fromString(a[0]).toString();
                    int to=Integer.parseInt(a[1]), amount=Integer.parseInt(a[2]);
                    try(var q=c.prepareStatement("SELECT recipient,amount FROM entries WHERE owner_id=? AND ref=?")){
                        q.setString(1,owner);q.setString(2,ref);
                        var row=q.executeQuery();
                        if(row.next()){
                            if(row.getInt(1)!=to||row.getInt(2)!=amount)throw new IllegalArgumentException();
                        }else{
                            if(amount>(to==3?savings:balance))throw new IllegalStateException();
                            balance+=to==3?amount:-amount;
                            savings+=to==0?amount:to==3?-amount:0;
                            try(var u=c.prepareStatement("UPDATE wallets SET balance=?, savings=? WHERE owner_id=?")){
                                u.setLong(1,balance);u.setLong(2,savings);u.setString(3,owner);u.executeUpdate();
                            }
                            try(var u=c.prepareStatement("INSERT INTO entries(owner_id,ref,recipient,amount,posted) VALUES(?,?,?,?,?)")){
                                u.setString(1,owner);u.setString(2,ref);u.setInt(3,to);u.setInt(4,amount);u.setLong(5,System.currentTimeMillis());u.executeUpdate();
                            }
                        }
                    }
                }
                var rows=new StringJoiner(",");
                try(var q=c.prepareStatement("SELECT recipient,amount,posted,ref FROM entries WHERE owner_id=? ORDER BY seq DESC LIMIT 100")){
                    q.setString(1,owner);var rs=q.executeQuery();
                    while(rs.next())rows.add("["+rs.getInt(1)+","+rs.getLong(2)+","+rs.getLong(3)+",\""+rs.getString(4)+"\"]");
                }
                c.commit();
                return "["+balance+","+savings+",["+rows+"]]";
            }catch(Exception e){c.rollback();throw e;}
        }
    }
    static void respond(HttpExchange x,int status,String data)throws java.io.IOException{
        byte[] bytes=data.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Cache-Control","private, no-store");
        x.getResponseHeaders().set("Content-Type","application/json");
        x.sendResponseHeaders(status,bytes.length);
        try(var out=x.getResponseBody()){out.write(bytes);}
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("test")){test();return;}
        var uri=URI.create(System.getenv("DATABASE_URL"));
        var login=uri.getUserInfo().split(":",2);
        props.setProperty("user",login[0]);props.setProperty("password",login[1]);
        url="jdbc:postgresql://"+uri.getHost()+":5432"+uri.getPath()+"?connectTimeout=6&socketTimeout=12";
        init();
        var server=HttpServer.create(new InetSocketAddress(Integer.parseInt(System.getenv().getOrDefault("PORT","8080"))),32);
        server.createContext("/health",x->respond(x,200,"true"));
        server.createContext("/api/ledger",x->{
            String key=x.getRequestHeaders().getFirst("X-Wallet");
            if(key==null||!key.matches("[a-f0-9-]{36}")||!Set.of("GET","POST").contains(x.getRequestMethod())){
                respond(x,400,"false");return;
            }
            try{
                String owner=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
                String body=x.getRequestMethod().equals("POST")?new String(x.getRequestBody().readNBytes(80),StandardCharsets.UTF_8):null;
                respond(x,200,ledger(owner,body));
            }catch(IllegalArgumentException e){respond(x,400,"false");}
            catch(IllegalStateException e){respond(x,409,"false");}
            catch(Exception e){respond(x,503,"false");}
        });
        server.setExecutor(Executors.newFixedThreadPool(6));server.start();
    }
    static void test()throws Exception{
        init();
        String tx=UUID.randomUUID()+",0,250000";
        var first=ledger("a",tx);
        if(!first.startsWith("[3000000,1050000,")||!first.equals(ledger("a",tx)))throw new AssertionError();
        try{ledger("a",tx+"0");throw new AssertionError();}catch(IllegalArgumentException ok){}
        try{ledger("a",UUID.randomUUID()+",1,3100000");throw new AssertionError();}catch(IllegalStateException ok){}
        if(!first.equals(ledger("a",null)))throw new AssertionError();
        if(!ledger("b",null).equals("[3250000,800000,[]]"))throw new AssertionError();
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Integer> spend=()->{try{ledger("b",UUID.randomUUID()+",2,2000000");return 1;}catch(IllegalStateException e){return 0;}};
            var results=pool.invokeAll(List.of(spend,spend));
            if(results.get(0).get()+results.get(1).get()!=1)throw new AssertionError();
        }
        System.out.println("Transfer, replay, conflict, overdraft, isolation and concurrent spending passed");
    }
}
