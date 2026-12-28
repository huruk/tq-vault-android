package local.tq.catalog;

import android.content.Context;
import android.content.pm.*;
import android.util.Log;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** A cache is published only after both files were built for one installed version. */
final class InstalledGame {
    static final String GAME="com.dotemu.titanquest";
    static final String FORMAT="ledger-v5-";
    final ApplicationInfo app;
    final File directory;
    final String version;
    InstalledGame(Context context)throws PackageManager.NameNotFoundException{
        PackageInfo info=context.getPackageManager().getPackageInfo(GAME,0);
        app=info.applicationInfo;
        version=info.versionName;
        directory=new File(context.getFilesDir(),FORMAT+info.lastUpdateTime);
    }
    boolean ready(){
        return new File(directory,"book.json").length()>0 && new File(directory,"records.gz").length()>0;
    }
    synchronized static File prepare(Context context)throws Exception{
        InstalledGame game=new InstalledGame(context);
        if(game.ready())return game.directory;
        List<String> paths=new ArrayList<>();
        if(game.app.splitSourceDirs!=null)Collections.addAll(paths,game.app.splitSourceDirs);
        paths.add(game.app.sourceDir);
        long start=android.os.SystemClock.elapsedRealtime();
        Path tmp=Files.createTempDirectory(context.getFilesDir().toPath(),"build-game-");
        try{
            GameCatalog builder=new GameCatalog();
            builder.generate(paths,tmp.toFile());
            if(!game.directory.equals(new InstalledGame(context).directory))
                throw new IOException("Game updated during catalog build");
            // An incomplete or interrupted older cache cannot be reused.
            if(game.directory.exists())clear(game.directory.toPath());
            Files.move(tmp,game.directory.toPath(),StandardCopyOption.ATOMIC_MOVE);
            Log.i("LedgerCatalog","Built from installed game "+game.version+" in "+
                (android.os.SystemClock.elapsedRealtime()-start)+" ms, records="+builder.records+
                ", sets="+builder.sets.size()+", recipes="+builder.recipes.size()+", gear="+builder.gear.size());
        }finally{
            if(Files.exists(tmp))clear(tmp);
        }
        return game.directory;
    }
    private static void clear(Path folder)throws IOException{
        Files.deleteIfExists(folder.resolve("records.gz"));
        Files.deleteIfExists(folder.resolve("book.json"));
        Files.deleteIfExists(folder);
    }
}
