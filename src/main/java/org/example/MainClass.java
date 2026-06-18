package org.example;
import java.io.File;
import java.io.IOException;
import java.sql.*;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
public class MainClass {
    private static final Logger logger =
            LogManager.getLogger(MainClass.class);
    public static void main(String[] args) {
        logger.info("Application Started");
        File folder = new File("src/main/resources/xmlFiles");
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".xml"));
        if (files == null || files.length == 0) {
            logger.warn("No XML files found.");
            return;
        }
        for (File file : files) {
            try {
                logger.info("Reading : {}", file.getName());
                if (file.length() == 0) {
                    logger.warn("File is empty: {}", file.getName());
                    continue;
                }
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                DocumentBuilder builder = factory.newDocumentBuilder();
                Document document = builder.parse(file);
                document.getDocumentElement().normalize();
                Connection connection = ConnectionDB.getConnection();
                String dateAndTime = getTagValue(document, "DateAndTime");
                String dateId = getTagValue(document, "DateId");
                String newsItemId = getTagValue(document, "NewsItemId");

                String checkSql =
                        "SELECT COUNT(*) FROM data WHERE news_item_id = ?";
                PreparedStatement checkStatement = connection.prepareStatement(checkSql);
                checkStatement.setString(1, newsItemId);
                ResultSet checkResult = checkStatement.executeQuery();
                if (checkResult.next() && checkResult.getInt(1) > 0) {
                    logger.warn("Duplicate NewsItemId found in file {}: {}", file.getName(), newsItemId);

                    checkResult.close();
                    checkStatement.close();
                    connection.close();
                    continue;
                }
                checkResult.close();
                checkStatement.close();
                String sql =
                        "INSERT INTO data " +
                                "(date_and_time, date_id, news_item_id) " +
                                "VALUES (?, ?, ?)";
                PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                statement.setString(1, dateAndTime);
                if (!dateId.isEmpty()) {
                    statement.setLong(2, Long.parseLong(dateId));
                } else {
                    statement.setNull(2, Types.BIGINT);
                }
                statement.setString(3, newsItemId);
               statement.executeUpdate();

                ResultSet generatedKeys = statement.getGeneratedKeys();
                long dataTableId = 0;
                if (generatedKeys.next()) {
                    dataTableId = generatedKeys.getLong(1);
                }
                generatedKeys.close();
                logger.info("Data record inserted successfully.");
                String dateLineDate = getTagValue(document, "DateLineDate");
                String descriptiveMetadataSql =
                        "INSERT INTO descriptive_metadata " +
                                "(data_id, date_line_date) " +
                                "VALUES (?, ?)";
                PreparedStatement descriptiveStatement = connection.prepareStatement(descriptiveMetadataSql, Statement.RETURN_GENERATED_KEYS);
                descriptiveStatement.setLong(1, dataTableId);
                if (!dateLineDate.isEmpty()) {
                    descriptiveStatement.setLong(2, Long.parseLong(dateLineDate));
                } else {
                    descriptiveStatement.setNull(2, Types.BIGINT);
                }
                descriptiveStatement.executeUpdate();
                ResultSet metadataKeys = descriptiveStatement.getGeneratedKeys();
                long descriptiveMetadataId = 0;
                if (metadataKeys.next()) {
                    descriptiveMetadataId = metadataKeys.getLong(1);
                }
                metadataKeys.close();
                descriptiveStatement.close();
                logger.info("Descriptive metadata inserted successfully.");

                NodeList properties = document.getElementsByTagName("Property");
                String articleSql = "INSERT INTO article " +
                        "(date_id, headline, sub_headline, byline, " +
                        "author, info, end_of_story, colour_r, colour_g, colour_b) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
                PreparedStatement articleStatement = connection.prepareStatement(articleSql, Statement.RETURN_GENERATED_KEYS);
                String propertySql =
                        "INSERT INTO property " +
                                "(parent_type, parent_id, formal_name, value_ref, property_value) " +
                                "VALUES (?, ?, ?, ?, ?)";
                PreparedStatement propertyStatement = connection.prepareStatement(propertySql);
                String formalName = null;
                for (int i = 0; i < properties.getLength(); i++) {
                    Element property = (Element) properties.item(i);
                    formalName = property.getAttribute("FormalName");
                    String value = property.getAttribute("Value");
                    String valueRef = property.getAttribute("ValueRef");
                    propertyStatement.setString(1, "data_metadata");
                    propertyStatement.setLong(2, descriptiveMetadataId);
                    propertyStatement.setString(3, formalName);
                    propertyStatement.setString(4, valueRef);
                    propertyStatement.setString(5, value);
                    propertyStatement.executeUpdate();

                }

                propertyStatement.close();
                logger.info("Successfully inserted {} properties.", properties.getLength());

                String headline = getTagValue(document, "HeadLine");
                String subHeadline = getTagValue(document, "SubHeadLine");
                String byLine = getTagValue(document, "ByLine");
                String author = getTagValue(document, "Author");
                String info = getTagValue(document, "info");
                NodeList endOfStoryList = document.getElementsByTagName("EndOfStory");
                String endOfStory = "";
                if (endOfStoryList.getLength() > 0) {
                    Element endOfStoryElement = (Element) endOfStoryList.item(0);
                    endOfStory = endOfStoryElement.getAttribute("Value");
                }

                NodeList colourList = document.getElementsByTagName("Colour");
                String colourR = "";
                String colourG = "";
                String colourB = "";
                if (colourList.getLength() > 0) {
                    Element colour = (Element) colourList.item(0);
                    colourR = colour.getAttribute("r");
                    colourG = colour.getAttribute("g");
                    colourB = colour.getAttribute("b");
                }

                articleStatement.setLong(1, dataTableId);
                articleStatement.setString(2, headline);
                articleStatement.setString(3, subHeadline);
                articleStatement.setString(4, byLine);
                articleStatement.setString(5, author);
                articleStatement.setString(6, info);
                articleStatement.setBoolean(7, "true".equalsIgnoreCase(endOfStory));
                if (!colourR.isEmpty()) {
                    articleStatement.setInt(8, (int) Double.parseDouble(colourR));
                } else {
                    articleStatement.setNull(8, Types.INTEGER);
                }
                if (!colourG.isEmpty()) {
                    articleStatement.setInt(9, (int) Double.parseDouble(colourG));
                } else {
                    articleStatement.setNull(9, Types.INTEGER);
                }
                if (!colourB.isEmpty()) {
                    articleStatement.setInt(10, (int) Double.parseDouble(colourB));
                } else {
                    articleStatement.setNull(10, Types.INTEGER);
                }
                articleStatement.executeUpdate();
                ResultSet articleKeys = articleStatement.getGeneratedKeys();
                long articleId = 0;
                if (articleKeys.next()) {
                    articleId = articleKeys.getLong(1);
                }
                articleKeys.close();
                articleStatement.close();
                logger.info("Article inserted successfully.");


                NodeList paragraphs = document.getElementsByTagName("P");
                String paragraphSql =
                        "INSERT INTO article_paragraph " +
                                "(article_id, paragraph_order, paragraph_text) " +
                                "VALUES (?, ?, ?)";
                PreparedStatement paragraphStatement =
                        connection.prepareStatement(paragraphSql);
                for (int i = 0; i < paragraphs.getLength(); i++) {
                    String paragraphText = paragraphs.item(i).getTextContent().trim();
                    int paragraphOrder = i + 1;
                    paragraphStatement.setLong(1, articleId);
                    paragraphStatement.setInt(2, paragraphOrder);
                    paragraphStatement.setString(3, paragraphText);
                    paragraphStatement.executeUpdate();

                }
                paragraphStatement.close();
                logger.info("Successfully inserted {} paragraphs.", paragraphs.getLength());

                NodeList newsComponents = document.getElementsByTagName("NewsComponent");
                String newsComponentSql =
                        "INSERT INTO news_component " +
                                "(article_id, essential, equivalents_list, " +
                                "caption, photo_credits, photo_agency, image_id) " +
                                "VALUES (?, ?, ?, ?, ?, ?, ?)";

                PreparedStatement newsComponentStatement = connection.prepareStatement(newsComponentSql);
                for (int i = 0; i < newsComponents.getLength(); i++) {
                    Element newsComponent = (Element) newsComponents.item(i);
                    String essential = newsComponent.getAttribute("Essential");
                    String equivalentsList = newsComponent.getAttribute("EquivalentsList");
                    String caption = "";
                    String photoCredit = "";
                    String photoAgency = "";
                    String imageId = "";
                    NodeList captionList = newsComponent.getElementsByTagName("Caption");
                    if (captionList.getLength() > 0) {
                        caption = captionList.item(0).getTextContent().trim();
                    }
                    NodeList photoCreditList = newsComponent.getElementsByTagName("PhotoCredit");
                    if (photoCreditList.getLength() > 0) {
                        photoCredit = photoCreditList.item(0).getTextContent().trim();
                    }
                    NodeList photoAgencyList = newsComponent.getElementsByTagName("PhotoAgency");
                    if (photoAgencyList.getLength() > 0) {
                        photoAgency = photoAgencyList.item(0).getTextContent().trim();
                    }
                    NodeList imageList = newsComponent.getElementsByTagName("Image");
                    if (imageList.getLength() > 0) {
                        Element image = (Element) imageList.item(0);
                        imageId = image.getAttribute("ID");
                    }
                    newsComponentStatement.setLong(1, articleId);
                    newsComponentStatement.setString(2, essential);
                    newsComponentStatement.setString(3, equivalentsList);
                    newsComponentStatement.setString(4, caption);
                    newsComponentStatement.setString(5, photoCredit);
                    newsComponentStatement.setString(6, photoAgency);
                    newsComponentStatement.setString(7, imageId);
                    newsComponentStatement.executeUpdate();


                }
                newsComponentStatement.close();
                logger.info("Successfully inserted {} news components.", newsComponents.getLength());
                String documentFileSql =
                        "INSERT INTO document_file " +
                                "(data_id, article_id, file_type, href, size_in_bytes, creation_time) " +
                                "VALUES (?, ?, ?, ?, ?, ?)";
                PreparedStatement documentFileStatement = connection.prepareStatement(documentFileSql);
                NodeList pagePdfList = document.getElementsByTagName("PagePDF");
                for (int i = 0; i < pagePdfList.getLength(); i++) {
                    Element pagePdf = (Element) pagePdfList.item(i);
                    String href = pagePdf.getAttribute("Href");
                    NodeList sizeList = pagePdf.getElementsByTagName("SizeInBytes");
                    String sizeInBytes = "";
                    if (sizeList.getLength() > 0) {
                        sizeInBytes = sizeList.item(0).getTextContent().trim();
                    }
                    String creationTime = pagePdf.getAttribute("CreationTime");
                    documentFileStatement.setLong(1, dataTableId);
                    documentFileStatement.setLong(2, articleId);
                    documentFileStatement.setString(3, "page_pdf");
                    documentFileStatement.setString(4, href);
                    if (!sizeInBytes.isEmpty()) {
                        documentFileStatement.setLong(5, Long.parseLong(sizeInBytes));
                    } else {
                        documentFileStatement.setNull(5, Types.BIGINT);
                    }
                    documentFileStatement.setString(6, creationTime);
                    documentFileStatement.executeUpdate();
                }
                logger.info("Successfully inserted {} PagePDF records.", pagePdfList.getLength());
                NodeList articlePdfList = document.getElementsByTagName("ArticlePDF");
                for (int i = 0; i < articlePdfList.getLength(); i++) {
                    Element articlePdf = (Element) articlePdfList.item(i);
                    String href = articlePdf.getAttribute("Href");
                    NodeList sizeList = articlePdf.getElementsByTagName("SizeInBytes");
                    String sizeInBytes = "";
                    if (sizeList.getLength() > 0) {
                        sizeInBytes = sizeList.item(0).getTextContent().trim();
                    }
                    String creationTime = articlePdf.getAttribute("CreationTime");
                    documentFileStatement.setLong(1, dataTableId);
                    documentFileStatement.setLong(2, articleId);
                    documentFileStatement.setString(3, "article_pdf");
                    documentFileStatement.setString(4, href);
                    if (!sizeInBytes.isEmpty()) {
                        documentFileStatement.setLong(5, Long.parseLong(sizeInBytes));
                    } else {
                        documentFileStatement.setNull(5, Types.BIGINT);
                    }
                    documentFileStatement.setString(6, creationTime);
                    documentFileStatement.executeUpdate();

                }
                documentFileStatement.close();
                logger.info("Successfully inserted {} ArticlePDF records.", articlePdfList.getLength());
                statement.close();
                connection.close();
                logger.info("Successfully processed file : {}", file.getName());
            } catch (IOException | SAXException | ParserConfigurationException e) {
                logger.error("Exception occurred", e);
            } catch (SQLException e) {
                logger.error("Database Error", e);
            }
        }
    }
    private static String getTagValue(Document document,
                                      String tagName) {
        NodeList nodeList = document.getElementsByTagName(tagName);
        if (nodeList.getLength() > 0 && nodeList.item(0) != null) {
            return nodeList.item(0).getTextContent().trim();
        }
        return "";
    }
}