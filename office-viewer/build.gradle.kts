plugins {
  id("phantom-plugin")
}

version = "0.1.0"

dependencies {
  // Apache POI (Apache 2.0): poi reads xls/doc/ppt containers, poi-ooxml the xlsx/docx/pptx ones, poi-scratchpad the
  // old Word and PowerPoint formats. log4j-api stays packed: POI calls it directly and the platform does not ship it;
  // with no log4j-core next to it, POI's logging goes nowhere.
  implementation("org.apache.poi:poi:5.4.1")
  implementation("org.apache.poi:poi-ooxml:5.4.1")
  implementation("org.apache.poi:poi-scratchpad:5.4.1")
}
