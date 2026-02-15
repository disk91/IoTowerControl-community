/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    This software component is proprietary and may not be used without prior agreement
 *    and obtaining a license provided by its author. This software must not be
 *    redistributed in source code form that could be converted to a free/open-source license.
 *
 *    The above copyright notice and this permission notice shall be included in all copies or
 *    substantial portions of the Software.
 *
 *    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 *    FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS
 *    OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 *    WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 *    IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.disk91.tickets.services;

import com.disk91.common.config.CommonConfig;
import com.disk91.common.interfaces.llm.KnowledgeDocumentBody;
import com.disk91.common.interfaces.llm.LlmQueryBody;
import com.disk91.common.interfaces.llm.LlmQueryResponseItf;
import com.disk91.common.services.LLMService;
import com.disk91.common.tools.*;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.tickets.config.TicketsConfig;
import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.pdb.entities.PrivTicketMessage;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import com.disk91.tickets.pdb.repositories.PrivTicketMessageRepository;
import com.disk91.tickets.pdb.repositories.PrivTicketRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

@Service
public class PrivTicketsKBService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // =====================================================================================================
    // IDs
    // =====================================================================================================

    protected final String PUBLIC_KB_ID = "ticket-public-kb";
    protected final String PRIVATE_KB_ID = "ticket-private-kb";


    // =====================================================================================================
    // Construction & Wiring
    // =====================================================================================================
    protected final CommonConfig commonConfig;
    protected final PrivTicketRepository privTicketRepository;
    protected final PrivTicketMessageRepository privTicketMessageRepository;
    protected final TicketsConfig ticketsConfig;
    protected final LLMService llmService;

    // when we want to return to anonymous user a fake ticket id let's have a system to make it real a bit...
    protected long fakeTicketId = 625;

    public PrivTicketsKBService(
            CommonConfig _commonConfig,
            PrivTicketRepository _privTicketRepository,
            PrivTicketMessageRepository _privTicketMessageRepository,
            TicketsConfig _ticketsConfig,
            LLMService _llmService
    ) {
        this.commonConfig = _commonConfig;
        this.privTicketRepository = _privTicketRepository;
        this.privTicketMessageRepository = _privTicketMessageRepository;
        this.ticketsConfig = _ticketsConfig;
        this.llmService = _llmService;
    }

    // =====================================================================================================
    // Propose response with AI

    /**
     * User is requesting AI to propose a response for a ticket, based on AI search on KB.
     */
    public LlmQueryResponseItf proposePrivateResponseWithAI(PrivTicket ticket) throws ITParseException{

        LlmQueryBody query = new LlmQueryBody();
        query.setKnowledgeBaseId(PRIVATE_KB_ID);
        query.setQuery(this.ticketToKbDocument(ticket,true)[1]);
        query.setTopK(5);

        try {
            return llmService.queryWithRag(query);

        } catch (Exception e) {
            log.warn("[tickets] Error while proposing AI response for ticket {}, error : {}", ticket.getId(), e.getMessage());
            throw new ITParseException(e.getMessage());
        }

    }



    // =====================================================================================================
    // Interactive API

    /**
     * Add one ticket to the KB if eligible, update it if already exist
     * @param ticket
     */
    public void processOneTicket(PrivTicket ticket) {
        try {
            if (ticket.isFaqEligible() || ticket.isFaqPublic() || ticket.getStatus() == PrivTicketStatus.CLOSED_KB) {
                String[] docData = ticketToKbDocument(ticket,false);
                KnowledgeDocumentBody doc = new KnowledgeDocumentBody();
                doc.setDocumentId("" + ticket.getId());
                doc.setTitle(docData[0]);
                doc.setContent(docData[1]);
                doc.setSourceUrl("");

                // ticket eligible for KB, we process it
                if (    ticket.isFaqPublic()
                     && (    ticket.getStatus() == PrivTicketStatus.CLOSED_KB
                          || ticket.getStatus() == PrivTicketStatus.CLOSED )
                ) {
                    if ( llmService.knowledgeDocumentExists(PUBLIC_KB_ID, "" + ticket.getId()) ){
                        llmService.deleteDocument(PUBLIC_KB_ID, "" + ticket.getId());
                    }
                    doc.setCategory(PUBLIC_KB_ID);
                    llmService.addDocument(PUBLIC_KB_ID, doc);
                }

                // Ticket eligible for private KB, we process it
                if ( llmService.knowledgeDocumentExists(PRIVATE_KB_ID, "" + ticket.getId()) ){
                    llmService.deleteDocument(PRIVATE_KB_ID, "" + ticket.getId());
                }
                doc.setCategory(PRIVATE_KB_ID);
                llmService.addDocument(PRIVATE_KB_ID, doc);

            } else {
                // remove ticket if exist in KB
                if ( llmService.knowledgeDocumentExists(PRIVATE_KB_ID, "" + ticket.getId()) ){
                   llmService.deleteDocument(PRIVATE_KB_ID, "" + ticket.getId());
                   if ( llmService.knowledgeDocumentExists(PUBLIC_KB_ID, "" + ticket.getId()) ){
                       llmService.deleteDocument(PUBLIC_KB_ID, "" + ticket.getId());
                   }
                }
            }
        } catch (ITNotFoundException | ITParseException x){
            log.warn("[tickets] Error while processing ticket {} for KB, not found : {}", ticket.getId(), x.getMessage());
        }
    }

    // =====================================================================================================

    /**
     * Increase markdown header levels to ensure minimum level is at count
     * @param markdownContent - The markdown content to process
     * @param count - The target minimum level for headers
     * @return The markdown content with adjusted header levels
     */
    protected String increaseMarkdownHeaderLevels(String markdownContent, int count) {
        if (markdownContent == null || markdownContent.isEmpty()) {
            return markdownContent;
        }

        // Find minimum header level in document
        int minLevel = 7; // Higher than max possible (6)
        String[] lines = markdownContent.split("\n");
        for (String line : lines) {
            if (line.matches("^#{1,6}\\s+.*")) {
                int level = 0;
                for (char c : line.toCharArray()) {
                    if (c == '#') level++;
                    else break;
                }
                if (level < minLevel) {
                    minLevel = level;
                }
            }
        }

        // Calculate how many '#' to add
        int toAdd = count - minLevel;
        if (toAdd <= 0) {
            return markdownContent;
        }

        String prefix = "#".repeat(toAdd);
        return markdownContent.replaceAll("(?m)^(#{1,6})(\\s)", prefix+"$1$2");
    }

    /**
     * Convert a Ticket into a KB document for LLM.
     * In Query mode, we expect the LLM to provide a proposal based on the ticket content, the formating is a bit
     * different. The other mode is to store the responses in KB.
     * String[0] : title
     * String[1] : document content
     */
    protected String[] ticketToKbDocument(PrivTicket ticket, boolean queryMode) throws ITParseException {

        StringBuilder ticketContent = new StringBuilder();

        // --------------------------------
        // get the related responses
        List<PrivTicketMessage> responses = privTicketMessageRepository.findByTicketIdOrderByCreationMsAsc(ticket.getId());

        // --------------------------------
        // Extract the right contents and obfuscate

        String topic = PrivTicketsService.obfuscateTicketContentPersonalData(ticket.getTopic());
        String content = (ticket.getLlmDescription() != null && !ticket.getLlmDescription().isEmpty())?
                increaseMarkdownHeaderLevels(ticket.getLlmDescription(),2) :
                increaseMarkdownHeaderLevels(PrivTicketsService.obfuscateTicketContentPersonalData(ticket.getContent()),2);
        String techContext = (ticket.getTechContext() != null && !ticket.getTechContext().isEmpty())?
                PrivTicketsService.obfuscateTicketContentPersonalData(ticket.getTechContext())
                : null;

        ticketContent.append("# Title : ").append(topic).append("\n\n");
        ticketContent.append("## Problem description : \n").append(content).append("\n\n");
        if ( techContext != null ) {
            ticketContent.append("## Technical context : \n").append(techContext).append("\n\n");
        }
        ticketContent.append("---\n");

        // --------------------------------
        // Add the responses

        if ( responses != null && !responses.isEmpty()) {
            if ( queryMode ) {
                ticketContent.append("## Additional elements discussed with support : ").append("\n\n");
            } else {
                ticketContent.append("## Additional elements and solution found : ").append("\n\n");
            }
            for ( PrivTicketMessage response : responses ) {
                if ( response.getLlmDescription() != null && !response.getLlmDescription().isEmpty() ) {
                    // if a specific description for LLM is provided, we use it instead of the content
                    ticketContent.append("### Important element : \n");
                    ticketContent.append(increaseMarkdownHeaderLevels(response.getLlmDescription(),3)).append("\n\n");
                } else {
                    ticketContent.append("### Element : \n");
                    ticketContent.append(increaseMarkdownHeaderLevels(PrivTicketsService.obfuscateTicketContentPersonalData(response.getContent()),3)).append("\n\n");
                }
            }
        }

        return new String[] {topic, ticketContent.toString()};
    }


    // =====================================================================================================
    // Update the KB content with the ticket & FAQ information
    //
    // We have 2 type of KB:
    // - ticket-public-kb : contains the information that can be publicly shared, even without being logged
    // - ticket-private-kb : contains the information that can be shared only with logged users (+public one)
    //
    // On start, the KB sync is verified. Later the KB is updated with the ticket operations, on close, on delete
    //
    // =====================================================================================================

    @PostConstruct
    public void initPrivTicketsKBService() {

        List<PrivTicket> pubFaqTickets= privTicketRepository.findByFaqPublicTrueAndStatusIn(List.of(PrivTicketStatus.CLOSED_KB.name(), PrivTicketStatus.CLOSED.name()));
        processTicketsForKB("Public FAQ", PUBLIC_KB_ID, pubFaqTickets);

        List<PrivTicket> privFaqTickets = privTicketRepository.findByFaqEligibleTrueAndStatusIn(List.of(PrivTicketStatus.CLOSED_KB.name(), PrivTicketStatus.CLOSED.name()));
        List<PrivTicket> kbTickets = privTicketRepository.findByStatusIn(List.of(PrivTicketStatus.CLOSED_KB.name()));

        ArrayList<PrivTicket> allTickets = new ArrayList<>();
        allTickets.addAll(pubFaqTickets);
        allTickets.addAll(privFaqTickets);
        allTickets.addAll(kbTickets);
        processTicketsForKB("Private KB", PRIVATE_KB_ID, allTickets);

    }


    /**
     * Helper to process one KB document with a list of tickets
     */

    protected void processTicketsForKB(String kbName, String kbId, List<PrivTicket> tickets) {

        // Get current document list in KB
        HashMap<String,String> currentPublicKbDocs = new HashMap<>();
        try {
            List<String> publicKbDocs = llmService.listKnowledgeDocumentIds(kbId);
            for  (String doc : publicKbDocs) {
                currentPublicKbDocs.put(doc, doc);
            }
        } catch (ITNotFoundException ignored) {
        }

        long lastTrace = Now.NowUtcMs();
        int _tickets = tickets.size();
        int _done = 0;

        log.info("[tickets] Populating KB {} : verifying {} tickets", kbName, _tickets);

        for ( PrivTicket ticket : tickets ) {
            if ( Now.NowUtcMs() - lastTrace > 5000 ) {
                log.info("[tickets] Populating KB {} : {}/{}", kbName, _done, _tickets);
                lastTrace = Now.NowUtcMs();
            }

            try {
                if ( !currentPublicKbDocs.containsKey(""+ticket.getId()) ) {
                    if (!llmService.knowledgeDocumentExists(kbId, "" + ticket.getId())) {
                        // Add the document
                        String[] docData = ticketToKbDocument(ticket,false);
                        KnowledgeDocumentBody doc = new KnowledgeDocumentBody();
                        doc.setDocumentId("" + ticket.getId());
                        doc.setCategory(kbId);
                        doc.setTitle(docData[0]);
                        doc.setContent(docData[1]);
                        doc.setSourceUrl("");
                        llmService.addDocument(kbId, doc);
                    }
                    _done++;
                } else {
                    // remove from KB list to second step removal list
                    currentPublicKbDocs.remove(""+ticket.getId());
                }
            } catch (ITNotFoundException | ITParseException ignored) {}
        }
        log.info("[tickets] KB {} populated with {} new tickets, found {} to be removed", kbName, _done, currentPublicKbDocs.size());
        currentPublicKbDocs.forEach((docId, doc) -> {
            try {
                llmService.deleteDocument(kbId, docId);
            } catch (ITNotFoundException ignored) {}
        });
        log.info("[tickets] KB {} obsolete tickets cleared",kbName);

    }


}
