package com.github.gcolin.player;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.apache.lucene.index.IndexWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xml.sax.SAXException;

public class FideLoader {

    private Logger logger = LoggerFactory.getLogger(this.getClass());

    public void load(IndexWriter writer, String mdb) throws IOException {
        logger.info("load zip " + new File(mdb).getAbsolutePath());
        try (ZipInputStream zipInputStream = new ZipInputStream(new FileInputStream(mdb))) {
            ZipEntry entry = zipInputStream.getNextEntry();
            logger.info("load " + entry.getName());
            SAXParserFactory factory = secureSaxFactory();
            SAXParser parser = factory.newSAXParser();
            FideHandler handler = new FideHandler(writer);
            parser.parse(zipInputStream, handler);
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException(e);
        }
    }

    /** SAX factory with XXE defenses (no DOCTYPE / external entities). */
    static SAXParserFactory secureSaxFactory() throws ParserConfigurationException, SAXException {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        return factory;
    }
}
