package com.trader.qa;

import java.io.File;
import java.nio.file.Files;
import org.apache.pdfbox.Loader;
import org.junit.Test;
import static org.junit.Assert.*;

/** The files of every Android version and of the desktop have the page counts of testing/pdf/layout-reference.tsv. */
public class ReferencePageCountTest {
    @Test public void everyFileHasThePagesOfTheReference() throws Exception {
        int compared=0;
        for(String line:Files.readAllLines(new File("../../testing/pdf/layout-reference.tsv").toPath())){
            String[] column=line.split("\t");
            // The ar-* documents are written only by the JVM tests, which compare them themselves.
            if(!column[1].equals("pages")||column[0].startsWith("ar-"))continue;
            File file=new File(System.getProperty("pdf.fixture.dir"),column[0]+".pdf");
            assertTrue("Missing PDF: "+file,file.isFile());
            try(var pdf=Loader.loadPDF(file)){assertEquals(column[0],Integer.parseInt(column[2]),pdf.getNumberOfPages());}
            compared++;
        }
        assertEquals(10,compared);
    }
}
