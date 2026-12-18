package com.github.gcolin.player;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.xml.parsers.SAXParserFactory;
import org.junit.jupiter.api.Test;

class FideLoaderXxeTest {

    @Test
    void secureSaxFactoryDisablesDoctypeAndExternalEntities() throws Exception {
        SAXParserFactory factory = FideLoader.secureSaxFactory();
        assertTrue(factory.getFeature("http://apache.org/xml/features/disallow-doctype-decl"));
        assertFalse(factory.getFeature("http://xml.org/sax/features/external-general-entities"));
        assertFalse(factory.getFeature("http://xml.org/sax/features/external-parameter-entities"));
        assertFalse(factory.isXIncludeAware());
    }
}
