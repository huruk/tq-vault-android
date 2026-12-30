package local.tq.catalog;

import java.io.*;
import java.nio.file.*;
import java.util.zip.GZIPOutputStream;
import org.json.*;

public class SaveReaderTest {
    static final ByteArrayOutputStream data=new ByteArrayOutputStream();
    static void number(int n)throws IOException{
        new DataOutputStream(data).writeInt(Integer.reverseBytes(n));
    }
    static void word(String s)throws IOException{
        number(s.length());
        data.write(s.getBytes("ISO-8859-1"));
    }
    @org.junit.Test
    public void readsCharacterBankAndRejectsTruncation() throws Exception{
        data.reset();
        word("begin_block");number(0);word("stashVersion");number(6);
        word("fName");word("bank");word("sackWidth");number(8);word("sackHeight");number(10);
        word("numItems");number(1);word("stackCount");number(0);word("begin_block");number(0);
        word("baseName");word("Ring");
        for(String key:new String[]{"prefixName","suffixName","relicName","relicBonus"}){word(key);word("");}
        word("seed");number(1);word("var1");number(0);word("relicName2");word("");word("relicBonus2");word("");word("var2");number(0);
        word("end_block");number(0);byte[] bank=data.toByteArray();
        SaveReader reader=new SaveReader();reader.parseBank(bank,"Hero",1);
        assert reader.items.size()==1 && reader.items.get(0).bag.equals("Bank 2") && reader.items.get(0).hero.equals("Hero");
        data.reset();word("stashVersion");number(6);word("sackHeight");number(10);word("numItems");number(2);
        try{new SaveReader().parseBank(data.toByteArray(),"Hero",0);throw new AssertionError("Truncated bank accepted");}
        catch(SaveReader.Invalid expected){}
        JSONArray row=new JSONArray().put("Ring").put("Hero").put("Bank 2");
        assert ItemFilter.matches(java.util.Collections.emptySet(),"Bank",row);
        assert !ItemFilter.matches(java.util.Collections.emptySet(),"Bags",row);
    }
    @org.junit.Test
    public void verifyModel() throws Exception{
        data.reset();
        assert Requirements.equationKey("WeaponHunting_RangedOneHand").equals("bowLevelEquation");
        assert Requirements.calculate("((itemLevel-4) + (totalAttCount/2)) *0.9",16,4)==13;
        assert Requirements.calculate("itemLevel-1",12,2)==11;
        assert Requirements.calculate("21 + (((itemLevel-30)*0.5)+(totalAttCount*0.75))",40,3)==29;
        assert Requirements.calculate("unsupported",30,0)==0;
        word("myPlayerName");number(2);data.write("Jo".getBytes("UTF-32LE"));
        word("numberOfSacks");number(1);word("tempBool");number(0);
        for(int i=0;i<2;i++){
            word("baseName");word("Ring");
            for(String key:new String[]{"prefixName","suffixName","relicName","relicBonus"}){
                word(key);word("");
            }
            word("seed");number(i);word("var1");number(0);
            word("relicName2");word("");word("relicBonus2");word("");word("var2");number(0);
        }
        word("equipmentCtrlIOStreamVersion");number(1);
        ByteArrayOutputStream frame=new ByteArrayOutputStream();
        frame.write((data.size()+"\n").getBytes());data.writeTo(frame);
        try{
            new SaveReader().read(frame.toByteArray());
            throw new AssertionError("Truncated transfer accepted");
        }catch(SaveReader.Invalid expected){}
        frame.write("END\n".getBytes());
        SaveReader reader=new SaveReader();
        reader.read(frame.toByteArray());
        ByteArrayOutputStream full=new ByteArrayOutputStream();
        full.write(("C:"+data.size()+"\n").getBytes());data.writeTo(full);
        full.write("B0:0\nB1:0\nB2:0\nS0:0\nS1:0\nS2:0\n".getBytes());
        try{
            new SaveReader().read((full.toString("ISO-8859-1")+"END\n").getBytes("ISO-8859-1"));
            throw new AssertionError("Missing component page accepted");
        }catch(SaveReader.Invalid expected){}
        full.write("S3:0\nEND\n".getBytes());
        SaveReader emptyShared=new SaveReader();
        emptyShared.read(full.toByteArray());
        assert emptyShared.characters==1 && emptyShared.items.size()==2;
        Path file=Files.createTempFile("ledger-test",".gz");
        try{
            try(OutputStream out=new GZIPOutputStream(Files.newOutputStream(file))){
                out.write("ring\t[\"Ring\",\"ArmorJewelry_Ring\",\"Common\",[[3,[]]]]\n".getBytes());
            }
            JSONArray rows=reader.build(file.toFile());
            assert rows.length()==1;
            JSONArray row=rows.getJSONArray(0);
            assert row.getString(1).equals("Jo") && row.getString(2).equals("Bag 1");
            assert row.getInt(3)==2 && row.getInt(9)==2 && row.getInt(11)==3;
            Path dir=Files.createTempDirectory("ledger-fresh");
            Path catalog=Files.createDirectory(dir.resolve("game"));
            try{
                Files.copy(file,catalog.resolve("records.gz"));
                Files.write(catalog.resolve("book.json"),"{\"sets\":[],\"recipes\":[],\"grail\":[]}".getBytes());
                SaveReader.refresh(dir.toFile(),catalog.toFile(),frame.toByteArray());
                Path snapshot=dir.resolve("items.json");
                byte[] valid=Files.readAllBytes(snapshot);
                JSONObject first=new JSONObject(new String(valid,"UTF-8"));
                assert first.getJSONArray("items").getJSONArray(0).getInt(3)==2;
                assert first.has("sets");
                try{
                    SaveReader.refresh(dir.toFile(),catalog.toFile(),new byte[0]);
                    throw new AssertionError("Empty refresh accepted");
                }catch(SaveReader.Invalid expected){}
                assert java.util.Arrays.equals(valid,Files.readAllBytes(snapshot));
            }finally{
                Files.deleteIfExists(dir.resolve("items.json"));
                Files.deleteIfExists(catalog.resolve("records.gz"));
                Files.deleteIfExists(catalog.resolve("book.json"));
                Files.delete(catalog);
                Files.delete(dir);
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("Save reader checks passed");
    }
}
