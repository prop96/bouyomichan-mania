package jp.nicoreader;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

final class ArchiveImport {
    private static final long LIMIT = 96L * 1024 * 1024;
    private static final String[] VOICES = {"f1","f2","m1","m2","r1","imd1","jgr","dvd"};

    static File unpack(File archive, File stage) throws IOException {
        if (!stage.isDirectory() && !stage.mkdir()) throw new IOException("staging");
        try (ZipFile zip = open(archive)) {
            Set<String> seen = new HashSet<>();
            String base = stage.getCanonicalPath()+File.separator;
            byte[] buf = new byte[16384];
            long total=0; int entries=0;
            Enumeration<? extends ZipEntry> iterator = zip.entries();
            while (iterator.hasMoreElements()) {
                if (++entries>2048) throw new IOException("entry limit");
                ZipEntry entry=iterator.nextElement();
                String name=entry.getName().replace('\\','/');
                if (name.startsWith("/") || name.indexOf(':')>=0 || name.indexOf(0)>=0
                    || Arrays.asList(name.split("/",-1)).contains("..")
                    || Arrays.asList(name.split("/",-1)).contains("."))
                    throw new IOException("unsafe path");
                File file=new File(stage,name).getCanonicalFile();
                if (!file.getPath().startsWith(base)) throw new IOException("unsafe path");
                String key=file.getPath().toLowerCase(Locale.ROOT);
                if (!seen.add(key)) throw new IOException("duplicate path");
                if (entry.isDirectory()) {
                    if(!file.isDirectory() && !file.mkdirs()) throw new IOException("directory");
                    continue;
                }
                File parent=file.getParentFile();
                if(!parent.isDirectory() && !parent.mkdirs()) throw new IOException("directory");
                try(InputStream in=zip.getInputStream(entry); OutputStream os=new FileOutputStream(file)) {
                    CRC32 crc=new CRC32();
                    long size=0;
                    int n;
                    while((n=in.read(buf))!=-1) {
                        total+=n; size+=n;
                        if (total>LIMIT) throw new IOException("expanded size limit");
                        crc.update(buf,0,n);
                        os.write(buf,0,n);
                    }
                    if (entry.getSize()!=size || entry.getCrc()!=crc.getValue()) throw new IOException("archive CRC");
                }
            }
            File root=matches(stage)?stage:null;
            File[] children=stage.listFiles(File::isDirectory);
            if (children!=null) for(File dir:children) if (matches(dir)) {
                if(root!=null) throw new IOException("ambiguous executable");
                root=dir;
            }
            if(root==null) throw new IOException("main executable, ReadMe, or voice files missing");
            return root;
        }
    }

    private static ZipFile open(File archive) throws IOException {
        try { return new ZipFile(archive, StandardCharsets.UTF_8); }
        catch (ZipException invalidName) { return new ZipFile(archive, Charset.forName("windows-31j")); }
    }

    private static boolean matches(File dir) {
        if(!has(dir,"BouyomiChan.exe") || !has(dir,"ReadMe.txt")) return false;
        File voices=new File(dir,"AquesTalk");
        for (String v:VOICES) {
            File f=new File(voices,v);
            if (!has(f,"AquesTalk.dll") || !(has(f,"AqLicense.txt") || has(f,"AqLicence.txt"))) return false;
        }
        return true;
    }
    private static boolean has(File dir,String name) {
        File[] children=dir.listFiles();
        if(children!=null) for(File f:children)
            if(f.isFile() && f.length()>0 && f.getName().equalsIgnoreCase(name)) return true;
        return false;
    }
}