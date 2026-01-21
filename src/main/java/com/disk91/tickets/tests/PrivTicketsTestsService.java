package com.disk91.tickets.tests;

import com.disk91.common.config.CommonConfig;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.tickets.api.interfaces.PrivTicketCreationBody;
import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.services.PrivTicketsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;

@Service
public class PrivTicketsTestsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected PrivTicketsService privTicketsService;

    protected ArrayList<PrivTicket> toBeDeletedTickets = new ArrayList<>();

    /**
     * This function is creating tests for the ticket module
     *
     * @throws ITParseException
     */
    public void runTests() throws ITParseException {

        // Create anonymous ticket
        commonTestsService.info("[tickets] Create a valid anonymous ticket");
        PrivTicketCreationBody body = new PrivTicketCreationBody();
        body.setEmail("contact@foo.bar");
        body.setTopic("Test Anonymous Ticket Creation **bold** [link to clean](https//foo.bar)");
        body.setContent("This is a *test* ticket created during integration tests.\n " +
                "## with some markdown content. with https://linktoclean.com \n " +
                "and [link to clean](https//foo.bar) with ![img to clear](imageToRemove.jpg) \n");
        try {
            PrivTicket t = privTicketsService.createTicket(
                    null,
                    body,
                    commonTestsService.fakeRequest
            );
            toBeDeletedTickets.add(t);
            commonTestsService.success("[ticket] Ticket created with id {}", t.getId());
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.error("[ticket] failed to create ticket : {}", x.getMessage());
            throw new ITParseException("[users] failed in anonymous ticket creation");
        }

        // create an anonymous ticket with invalid email
        commonTestsService.info("[tickets] Create a invalid ticket due to email");
        body.setEmail("nothing");
        try {
            PrivTicket t = privTicketsService.createTicket(
                    null,
                    body,
                    commonTestsService.fakeRequest
            );
            toBeDeletedTickets.add(t);
            commonTestsService.error("[ticket] Ticket created with id {}", t.getId());
            throw new ITParseException("[users] failed in anonymous ticket creation with invalid email");
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.success("[ticket] failed to create ticket : {}", x.getMessage());
        }

        // create an anonymous ticket with valid email but malicious topic
        commonTestsService.info("[tickets] Create a invalid ticket due malicious topic");
        body.setEmail("contact@foo.bar");
        body.setTopic("Malicious <topic/>");
        try {
            PrivTicket t = privTicketsService.createTicket(
                    null,
                    body,
                    commonTestsService.fakeRequest
            );
            toBeDeletedTickets.add(t);
            commonTestsService.error("[ticket] Ticket created with id {}", t.getId());
            throw new ITParseException("[users] failed in anonymous ticket creation with malicious topic");
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.success("[ticket] failed to create ticket : {}", x.getMessage());
        }

        // create an anonymous ticket with valid email but malicious content
        commonTestsService.info("[tickets] Create a invalid ticket due malicious content");
        body.setTopic("Test Anonymous Ticket Creation **bold** [link to clean](https//foo.bar)");
        body.setContent("This is a malicious content <script>alert('hack');</script>");
        try {
            PrivTicket t = privTicketsService.createTicket(
                    null,
                    body,
                    commonTestsService.fakeRequest
            );
            toBeDeletedTickets.add(t);
            commonTestsService.error("[ticket] Ticket created with id {}", t.getId());
            throw new ITParseException("[users] failed in anonymous ticket creation with malicious content");
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.success("[ticket] failed to create ticket : {}", x.getMessage());
        }

    }


    public void cleanTests() {
        // Delete test tickets
        commonTestsService.info("[tickets] Cleaning up {} test ticket(s)", toBeDeletedTickets.size());
        for ( PrivTicket t : toBeDeletedTickets ) {
            try {
                privTicketsService.hardDeleteTicketCascadeMessages(t.getId());
                commonTestsService.info("[capture] Removing previous test tickets with ID {}", t.getId());
            } catch (ITNotFoundException x) {
                commonTestsService.error("[capture] Failed Removing previous test tickets with ID {}", t.getId());
            }
        }
    }

}

