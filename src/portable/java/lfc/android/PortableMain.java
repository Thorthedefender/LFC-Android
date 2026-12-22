package lfc.android;

public final class PortableMain {
    public static void main(String[] args){
        try{
            if(args.length>1)throw new IllegalArgumentException("Invalid arguments");
            PublicApplication application=new PublicApplication(new AppConfig(args.length==0?"local":args[0]));
            System.out.println(application.diagnostics());
            application.close();
        }catch(IllegalArgumentException error){
            System.err.println("Invalid development configuration");
            System.exit(2);
        }
    }
}
