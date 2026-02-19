package org.example;

import com.google.api.services.gmail.Gmail;

public class HelpDeskBot {



    public static void listUnreadTickets(){
        Gmail service = GoogleAuthHelper.getService();
    }
}
