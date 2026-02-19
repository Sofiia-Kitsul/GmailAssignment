package org.example;

import java.io.IOException;
import java.security.GeneralSecurityException;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public class Main {
    public static void main(String[] args) {
        try {
            GoogleAuthHelper.prepareGmailService();
        } catch (IOException e) {
            throw new RuntimeException(e);
        } catch (GeneralSecurityException e) {
            throw new RuntimeException(e);
        }

        HelpDeskBot.listUnreadTickets();

    }
}