package com.disk91.tickets.tests;

import com.disk91.common.config.CommonConfig;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.tickets.api.interfaces.PrivTicketCreationBody;
import com.disk91.tickets.api.interfaces.PrivTicketCreationResponseItf;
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
            // check the email encryption
            if ( t.getUserLogin().compareTo(body.getEmail()) == 0 ) {
                throw new ITParseException("[ticket] ticket email has not been encrypted");
            }
            if (!t.getUserLogin().startsWith("email_")) {
                throw new ITParseException("[ticket] ticket email has not been encrypted properly");
            }
            if ( t.getUserLogin().startsWith("email_null") ) {
                throw new ITParseException("[ticket] ticket email has not been encrypted properly (null case)");
            }

            toBeDeletedTickets.add(t);
            commonTestsService.success("[ticket] Ticket created with id {}", t.getId());
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.error("[ticket] failed to create ticket : {}", x.getMessage());
            throw new ITParseException("[ticket] failed in anonymous ticket creation");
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
            throw new ITParseException("[ticket] failed in anonymous ticket creation with invalid email");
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
            throw new ITParseException("[ticket] failed in anonymous ticket creation with malicious topic");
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
            throw new ITParseException("[ticket] failed in anonymous ticket creation with malicious content");
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.success("[ticket] failed to create ticket : {}", x.getMessage());
        }


        // create an anonymous ticket using the public function
        commonTestsService.info("[tickets] Create a valid ticket from public function");
        body.setContent("this is a good content");
        try {
            PrivTicketCreationResponseItf r = privTicketsService.createPublicTicket(
                    body,
                    commonTestsService.fakeRequest,
                    500
            );
            commonTestsService.info("Received the confirmation code {}",r.getConfirmationCode());

            // change 1 letter and it may be different
            body.setContent("this is a good contEnt");
            PrivTicketCreationResponseItf r2 = privTicketsService.createPublicTicket(
                    body,
                    commonTestsService.fakeRequest,
                    500
            );
            commonTestsService.info("Received the confirmation code {}",r2.getConfirmationCode());
            if ( r.getConfirmationCode().equals(r2.getConfirmationCode()) ) {
                commonTestsService.error("[ticket] Equal confirmation with different content");
                throw new ITParseException("[ticket] the two confirmation codes are identical, they should not be");
            }
            Now.sleep(500); // time slot out
            PrivTicketCreationResponseItf r3 = privTicketsService.createPublicTicket(
                    body,
                    commonTestsService.fakeRequest,
                    500
            );
            commonTestsService.info("Received the confirmation code {}",r3.getConfirmationCode());
            if ( r2.getConfirmationCode().equals(r3.getConfirmationCode()) ) {
                commonTestsService.error("[ticket] Equal confirmation with different time slot");
                throw new ITParseException("[ticket] the two confirmation codes are identical, they should not be");
            }
            // test validation, should work as the we check slot-1
            body.setConfirmationCode(r2.getConfirmationCode());
            PrivTicketCreationResponseItf r4 = privTicketsService.createPublicTicket(
                    body,
                    commonTestsService.fakeRequest,
                    500
            );
            if ( r4.getTicketId() > 0 ) {
                commonTestsService.success("[ticket] Anonymous ticket has been created with id {}", r4.getTicketId());
                addTicketWithId(r4.getTicketId());
            }
            // test rejection with one more slot
            Now.sleep(510);
            try {
                PrivTicketCreationResponseItf r5 = privTicketsService.createPublicTicket(
                        body,
                        commonTestsService.fakeRequest,
                        500
                );
                commonTestsService.error("[ticket] Anonymous ticket has been created with id {}", r5.getTicketId());
                addTicketWithId(r5.getTicketId());
                throw new ITParseException("[ticket] Anonymous ticket failed to reject expired code.");
            } catch ( ITRightException x ) {
                commonTestsService.success("[ticket] correctly failed to create ticket after confirmation code timeout : {}", x.getMessage());
            }
        } catch (ITRightException | ITParseException | ITNotFoundException x) {
            commonTestsService.error("[ticket] failed to create ticket : {}", x.getMessage());
            throw new ITParseException("[ticket] failed in anonymous ticket from public function");
        }

        commonTestsService.info("[tickets] check encryption methods");
        String plain = "this is a plain test with ~~personal data~~ to be hide";
        String encrypted = privTicketsService.encryptTicketContentPersonalData(plain);
        commonTestsService.info("[ticket] encrypted content: {}",encrypted);
        String decrypted = privTicketsService.decryptTicketContentPersonalData(encrypted);
        commonTestsService.info("[ticket] decrypted content: {}",decrypted);
        if ( encrypted.contains("personal") ) {
            commonTestsService.error("[ticket] encryption method is not hiding personal data");
            throw new ITParseException("[ticket] encryption method is not hiding personal data");
        }
        if ( decrypted.compareTo(plain) != 0 ) {
            commonTestsService.error("[ticket] decrypted content is different from the plain one");
            throw new ITParseException("[ticket] decrypted content is different from the plain one");
        } else {
            commonTestsService.success("[ticket] encryption/decryption methods are working fine");
        }
        String obfuscated = PrivTicketsService.obfuscateTicketContentPersonalData(plain);
        commonTestsService.info("[ticket] plain obfuscated content: {}",obfuscated);
        if ( obfuscated.compareTo(plain) != 0 ) {
            commonTestsService.error("[ticket] plain obfuscated content is different from the plain one");
            throw new ITParseException("[ticket] plain obfuscated content is different from the plain one");
        } else {
            commonTestsService.success("[ticket] plain obfuscated method is working fine");
        }
        obfuscated = PrivTicketsService.obfuscateTicketContentPersonalData(encrypted);
        commonTestsService.info("[ticket] encrypted obfuscated content: {}",obfuscated);
        if ( obfuscated.compareTo(plain) == 0 ) {
            commonTestsService.error("[ticket] encrypted / obfuscated content is equal");
            throw new ITParseException("[ticket] encrypted / obfuscated content is equal");
        } else {
            if ( !obfuscated.contains("*************") ) {
                commonTestsService.error("[ticket] obfuscated content is not properly obfuscated");
                throw new ITParseException("[ticket] obfuscated content is not properly obfuscated");
            }
            commonTestsService.success("[ticket] obfuscated method is working fine");
        }

    }

    protected void addTicketWithId(long id) throws ITNotFoundException {
        try {
            PrivTicket t = privTicketsService.getTicketById(id);
            toBeDeletedTickets.add(t);
        } catch (ITNotFoundException x) {
            commonTestsService.error("[tickets] Failed to find ticket with id {} to add it to deletion list", id);
            throw x;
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

