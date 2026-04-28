package org.example;

import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.*;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.Scanner;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.nio.charset.StandardCharsets;

import java.io.IOException;

public class HelpDeskBot {



    public static void listUnreadTickets() throws IOException {
        Gmail service = GoogleAuthHelper.getService();

        ListMessagesResponse listResponse = service.users()
                .messages()
                .list("me")
                .setQ("is:unread label:inbox")
                .setMaxResults(10L)
                .execute();

        if (listResponse.getMessages() == null || listResponse.getMessages().isEmpty()) {
            System.out.println("No unread tickets found.");
            return;
        }

        System.out.println("--- Unread Tickets (latest 10) -----------------------");
        int count = 1;
        for (Message msgRef : listResponse.getMessages()) {
            Message fullMsg = service.users().messages()
                    .get("me", msgRef.getId())
                    .setFormat("metadata")
                    .setMetadataHeaders(Arrays.asList("Subject", "From"))
                    .execute();

            String subject = extractHeader(fullMsg, "Subject");
            String from    = extractHeader(fullMsg, "From");

            System.out.printf(" %d. %-40s | %s%n", count++, subject, from);
        }
        System.out.println("--------------------");
    }
    public static void unread() throws IOException {
        // List message IDs
        Gmail service = GoogleAuthHelper.getService();
        ListMessagesResponse listResponse = service.users()
                .messages()
                .list("me")           // "me" = the authenticated user
                .setMaxResults(10L)
                .execute();

        if (listResponse.getMessages() == null) {
            System.out.println("No messages found.");
            return;
        }

        // Fetch each message to get the Subject header
        for (Message msgRef : listResponse.getMessages()) {
            Message fullMsg = service.users().messages()
                    .get("me", msgRef.getId())
                    .setFormat("metadata")
                    .setMetadataHeaders(Collections.singletonList("Subject"))
                    .execute();

            String subject = extractHeader(fullMsg,"Subject");

            String from = extractHeader(fullMsg,"Subject");

            System.out.println("• " + subject);
        }
    }
    public static String extractHeader(Message object, String headerTitle) {
        String subject = object.getPayload().getHeaders()
                .stream()
                .filter(h -> headerTitle.equals(h.getName()))   // lambda: keep only the "Subject" header
                .map(h -> h.getValue())                        // lambda: extract its value string
                .findFirst()
                .orElse("(no header data)");
        return subject;
    }
    public static void searchTickets( String query){
        Gmail service = GoogleAuthHelper.getService();
        // STEP 1: Ask Gmail for a list of matching message IDs
        try {
            ListMessagesResponse searchResponse = service.users().messages()
                    .list("me")
                    .setQ(query)   // Same syntax as the Gmail search bar
                    .setMaxResults(20L)
                    .execute();
            if (searchResponse.getMessages() == null || searchResponse.getMessages().isEmpty()) {
                System.out.println("No matching tickets found for query: " + query);
                return;
            }


            // STEP 2: Loop over the lightweight references and fetch each full message
            for (Message msgRef : searchResponse.getMessages()) {

                // msgRef only has an ID right now — we use it to fetch the real email
                Message fullMsg = service.users().messages()
                        .get("me", msgRef.getId())
                        .setFormat("metadata")
                        .setMetadataHeaders(Arrays.asList("Subject", "From"))
                        .execute();

                // Extract specific headers by name (see extractHeader() explanation below)
                String subject = extractHeader(fullMsg, "Subject");
                String from = extractHeader(fullMsg, "From");
                String snippet = fullMsg.getSnippet();  // Short preview text — always included

                System.out.println(subject + " - " + from);
                System.out.println("  " + snippet);

            }
        }catch (IOException e) {
            System.out.println("Error: Unable to search tickets. " + e.getMessage());
        }
    }
    public static void readTicket(String messageId) throws Exception {
        Gmail service = GoogleAuthHelper.getService();
        // STEP 1: Fetch full message (not just metadata)
        Message message = service.users().messages()
                .get("me", messageId)
                .setFormat("full") // "full" gives us the entire MIME tree including body
                .execute();

        // STEP 2: Extract headers
        String subject = extractHeader(message, "Subject");
        String from    = extractHeader(message, "From");
        String date    = extractHeader(message, "Date");

        System.out.println("Subject: " + subject);
        System.out.println("From: " + from);
        System.out.println("Date: " + date);

        // STEP 3: Decode the plain-text body
        String body = "";
        String data = message.getPayload().getBody().getData();

        if (data != null) {
            // Single-part message
            byte[] bytes = Base64.getUrlDecoder().decode(data);
            body = new String(bytes, StandardCharsets.UTF_8);
        } else if (message.getPayload().getParts() != null) {
            // Multipart message — find text/plain part
            for (var part : message.getPayload().getParts()) {
                if ("text/plain".equals(part.getMimeType())) {
                    String partData = part.getBody().getData();
                    if (partData != null) {
                        byte[] bytes = Base64.getUrlDecoder().decode(partData);
                        body = new String(bytes, StandardCharsets.UTF_8);
                        break; // stop after first text/plain part
                    }
                }
            }
        }

        System.out.println("Body:\n" + (body.isEmpty() ? "(no plain text body)" : body));
    }
    public static void replyToTicket(String messageId, String replyBody) throws Exception {
        Gmail service = GoogleAuthHelper.getService();

        // STEP 1: Fetch original message to get threading info
        Message original = service.users().messages()
                .get("me", messageId)
                .setFormat("metadata")
                .setMetadataHeaders(Arrays.asList("Subject", "From", "Message-ID"))
                .execute();

        String originalSubject   = extractHeader(original, "Subject");
        String originalFrom      = extractHeader(original, "From");
        String originalMessageId = extractHeader(original, "Message-ID");
        String threadId          = original.getThreadId();

        // STEP 2: Build reply MimeMessage
        Session session = Session.getDefaultInstance(new Properties(), null);
        MimeMessage email = new MimeMessage(session);
        email.setFrom(new InternetAddress("me"));
        email.addRecipient(MimeMessage.RecipientType.TO, new InternetAddress(originalFrom));
        email.setSubject("Re: " + originalSubject);
        email.setText(replyBody);
        email.setHeader("In-Reply-To", originalMessageId);
        email.setHeader("References", originalMessageId);

        // STEP 3: Encode and send in the existing thread
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        email.writeTo(buffer);
        String encodedEmail = Base64.getUrlEncoder().encodeToString(buffer.toByteArray());

        Message gmailMessage = new Message();
        gmailMessage.setRaw(encodedEmail);
        gmailMessage.setThreadId(threadId);  // attaches reply to the conversation

        Message sent = service.users().messages().send("me", gmailMessage).execute();
        System.out.println("Reply sent! Message ID: " + sent.getId());
    }
    public static void applyLabel(String messageId, String labelName) throws IOException {
        Gmail service = GoogleAuthHelper.getService();

        // STEP 1: List all labels and search for a name match
        List<Label> labels = service.users().labels().list("me").execute().getLabels();
        String labelId = null;

        for (Label label : labels) {
            if (label.getName().equals(labelName)) {
                labelId = label.getId();
                break;
            }
        }

        // STEP 2: If not found, create it
        if (labelId == null) {
            Label newLabel = new Label()
                    .setName(labelName)
                    .setLabelListVisibility("labelShow")
                    .setMessageListVisibility("show");
            Label created = service.users().labels().create("me", newLabel).execute();
            labelId = created.getId();
            System.out.println("Created new label: " + labelName);
        }

        // STEP 3: Apply the label to the message
        ModifyMessageRequest request = new ModifyMessageRequest()
                .setAddLabelIds(Collections.singletonList(labelId))
                .setRemoveLabelIds(Collections.singletonList("UNREAD"));

        service.users().messages().modify("me", messageId, request).execute();
        System.out.println("Label '" + labelName + "' applied to message: " + messageId);
    }
    public static void trashTicket(String messageId){
        Gmail service = GoogleAuthHelper.getService();
        try{
            service.users().messages()
                    .trash("me", messageId)
                    .execute();
            System.out.println("Message moved to Trash (30-day retention)");

        } catch(IOException e){
            System.out.println("Error: Unable to move message to Trash.");
        }
    }
    public static void runMenu(Gmail service) {
        Scanner scanner = new Scanner(System.in);
        int choice = -1;

        while (choice != 0) {
            System.out.println("+----------------------------------+");
            System.out.println("|      Help-Desk Bot 🤖           |");
            System.out.println("|----------------------------------|");
            System.out.println("|  1. List unread tickets          |");
            System.out.println("|  2. Search tickets               |");
            System.out.println("|  3. Read full ticket             |");
            System.out.println("|  4. Reply to ticket              |");
            System.out.println("|  5. Label ticket IN_PROGRESS     |");
            System.out.println("|  6. Trash a ticket               |");
            System.out.println("|  0. Exit                         |");
            System.out.println("+----------------------------------+");
            System.out.print("Choice: ");

            try {
                choice = Integer.parseInt(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Please enter a number.");
                continue;
            }

            switch (choice) {
                case 1 -> {
                    try { listUnreadTickets(); }
                    catch (IOException e) { System.out.println("Error: " + e.getMessage()); }
                }
                case 2 -> {
                    System.out.print("Enter search query: ");
                    String query = scanner.nextLine().trim();
                    searchTickets(query);
                }
                case 3 -> {
                    System.out.print("Enter message ID: ");
                    String id = scanner.nextLine().trim();
                    try { readTicket(id); }
                    catch (Exception e) { System.out.println("Error: " + e.getMessage()); }
                }
                case 4 -> {
                    System.out.print("Enter message ID: ");
                    String id = scanner.nextLine().trim();
                    System.out.print("Enter reply text: ");
                    String reply = scanner.nextLine().trim();
                    try { replyToTicket(id, reply); }
                    catch (Exception e) { System.out.println("Error: " + e.getMessage()); }
                }
                case 5 -> {
                    System.out.print("Enter message ID: ");
                    String id = scanner.nextLine().trim();
                    try { applyLabel(id, "IN_PROGRESS"); }
                    catch (IOException e) { System.out.println("Error: " + e.getMessage()); }
                }
                case 6 -> {
                    System.out.print("Enter message ID: ");
                    String id = scanner.nextLine().trim();
                    System.out.print("Are you sure? (yes/no): ");
                    String confirm = scanner.nextLine().trim();
                    if (confirm.equalsIgnoreCase("yes")) {
                        trashTicket(id);
                    } else {
                        System.out.println("Trash cancelled.");
                    }
                }
                case 0 -> System.out.println("Goodbye!");
                default -> System.out.println("Invalid choice. Please enter 0-6.");
            }
        }
        scanner.close();
    }

}
