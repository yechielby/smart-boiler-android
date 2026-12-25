package il.boiler.demo;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** An app-private, no-backup inventory. Reading a damaged or unwritable inventory never grants a write. */
final class ScheduleHistory implements VerifiedScheduleWriter.History {
    private static final int MAX_BYTES=256*1024;
    private static final String FORMAT="schedule-evidence-v31\n";
    private final Path file;
    ScheduleHistory(File noBackupDir){file=new File(noBackupDir,"schedule-identity-v31.txt").toPath();}
    @Override public String read()throws IOException{
        try{
            if(Files.size(file)>MAX_BYTES)throw new IOException("Schedule inventory is too large");
            String content=new String(Files.readAllBytes(file),StandardCharsets.UTF_8);
            if(!content.startsWith(FORMAT))throw new IOException("Invalid schedule inventory");
            return content.substring(FORMAT.length());
        }catch(NoSuchFileException missing){return null;}
    }
    @Override public void write(String inventory)throws IOException{
        byte[] bytes=(FORMAT+inventory).getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_BYTES)throw new IOException("Schedule inventory is too large");
        Path temporary=Files.createTempFile(file.getParent(),"schedule-identity-",".tmp");
        try{
            try(FileOutputStream stream=new FileOutputStream(temporary.toFile())){
                stream.write(bytes);stream.getFD().sync();
            }
            Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            try(FileChannel directory=FileChannel.open(file.getParent(),StandardOpenOption.READ)){
                directory.force(true);
            }
        }finally{Files.deleteIfExists(temporary);}
    }
}
