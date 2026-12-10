plugins {
  id("phantom-plugin")
}

version = "0.1.1"

dependencies {
  // Apache POI (Apache 2.0): poi reads xls/doc/ppt containers, poi-ooxml the xlsx/docx/pptx ones, poi-scratchpad the
  // old Word and PowerPoint formats. log4j-api stays packed: POI calls it directly and the platform does not ship it;
  // with no log4j-core next to it, POI's logging goes nowhere.
  implementation("org.apache.poi:poi:5.4.1")
  implementation("org.apache.poi:poi-ooxml:5.4.1")
  implementation("org.apache.poi:poi-scratchpad:5.4.1")
}

// The platform puts commons-codec, -compress, -io and -lang3 on the IDE's boot class path in newer versions than POI 5.4.1
// asks for (Phantom 262: codec 1.21, compress 1.28, io 2.21, lang3 3.20), so the plugin uses those instead of packing
// its own. xmlbeans stays packed: the platform's copy is a product module (intellij.xml.xmlbeans) off the boot class path.
configurations.runtimeClasspath {
  exclude(group = "commons-codec", module = "commons-codec")
  exclude(group = "org.apache.commons", module = "commons-compress")
  exclude(group = "commons-io", module = "commons-io")
  exclude(group = "org.apache.commons", module = "commons-lang3")
}
