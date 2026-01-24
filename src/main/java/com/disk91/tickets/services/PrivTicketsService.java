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
import com.disk91.common.tools.*;
import com.disk91.tickets.api.interfaces.PrivTicketAbstractResponseItf;
import com.disk91.tickets.api.interfaces.PrivTicketCreationResponseItf;
import com.disk91.tickets.config.PrivTicketsMessages;
import com.disk91.tickets.config.TicketsConfig;
import com.disk91.tickets.pdb.repositories.PrivTicketMessageRepository;
import com.disk91.tickets.pdb.repositories.PrivTicketRepository;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.markdown.MarkdownRenderer;
import org.commonmark.renderer.text.TextContentRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import com.disk91.tickets.pdb.entities.sub.PrivTicketPriority;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import jakarta.servlet.http.HttpServletRequest;
import com.disk91.tickets.api.interfaces.PrivTicketCreationBody;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class PrivTicketsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // =====================================================================================================
    // Construction & Wiring
    // =====================================================================================================
    protected final UserCommon userCommon;
    protected final CommonConfig commonConfig;
    protected final PrivTicketRepository privTicketRepository;
    protected final PrivTicketMessageRepository privTicketMessageRepository;
    protected final TicketsConfig ticketsConfig;
    protected final EmailTools emailTools;
    protected final PrivTicketsMessages privTicketsMessages;

    // when we want to return to anonymous user a fake ticket id let's have a system to make it real a bit...
    protected long fakeTicketId = 625;

    public PrivTicketsService(
            UserCommon _userCommon,
            CommonConfig _commonConfig,
            PrivTicketRepository _privTicketRepository,
            PrivTicketMessageRepository _privTicketMessageRepository,
            TicketsConfig _ticketsConfig,
            EmailTools _emailTools,
            PrivTicketsMessages _privTicketsMessages
    ) {
        this.userCommon = _userCommon;
        this.commonConfig = _commonConfig;
        this.privTicketRepository = _privTicketRepository;
        this.privTicketMessageRepository = _privTicketMessageRepository;
        this.ticketsConfig = _ticketsConfig;
        this.emailTools = _emailTools;
        this.privTicketsMessages = _privTicketsMessages;
    }


    // =====================================================================================================
    // FRONT-END API / Ticket Creation ( not public )
    // =====================================================================================================

    protected static class myAbstractMarkdownVisitor extends org.commonmark.node.AbstractVisitor {
        @Override
        public void visit(org.commonmark.node.HtmlInline htmlInline) {
            // Reject HTML inline
            htmlInline.unlink();
        }

        @Override
        public void visit(org.commonmark.node.HtmlBlock htmlBlock) {
            // Reject HTML block
            htmlBlock.unlink();
        }

        @Override
        public void visit(org.commonmark.node.Link link) {
            // Validate link destination
            String label = extractText(link);
            String destination = link.getDestination();
            if (!isAllowedUrl(destination)) {

                Text replacement = new Text("[" + label + "][" + destination + "]");
                link.insertBefore(replacement);
                link.unlink();
            }
            visitChildren(link);
        }

        @Override
        public void visit(org.commonmark.node.Image image) {
            // Validate image destination
            String destination = image.getDestination();
            if (!isAllowedUrl(destination)) {
                // Replace markdown image by visible text: [image: alt] (url)
                String alt = extractText(image);
                Text replacement = new Text("[image: " + alt + "][" + destination + "]");
                image.insertBefore(replacement);
                image.unlink();
            }
            visitChildren(image);
        }

        /**
         * Extract concatenated text content from a markdown node
         *
         * @param node - Markdown AST node
         * @return Extracted text
         */
        private String extractText(Node node) {
            StringBuilder sb = new StringBuilder();
            node.accept(new AbstractVisitor() {
                @Override
                public void visit(Text text) {
                    sb.append(text.getLiteral());
                }
            });
            return sb.toString().isBlank() ? "link" : sb.toString();
        }

        /**
         * Validate allowed URL schemes for markdown links and images
         *
         * @param url - URL to validate
         * @return true if allowed
         */
        private boolean isAllowedUrl(String url) {

            // Reject empty or suspicious URLs
            if (url == null || url.isBlank()) return false;
            String lower = url.toLowerCase(Locale.ROOT);
            // Allow only safe schemes and specific domains
            // @TODO : adjust with local images or white listed domains if needed
            if (lower.startsWith("https://foo.bar")) return true;
            return false;
        }

    }

    /**
     * Create a new ticket
     *
     * A ticket is created by a user who may be anonymous (contact form) or an authenticated user.
     * The content can be written in Markdown and a minimal cleanup is performed to secure the content.
     * There will be a rejection in case of non-compliant content, an invalid email address, or rejection by a filter.
     * If everything goes well, the ticket is created and administrators are notified by email or other configured means.
     * In the case of an anonymous ticket creation, additional control measures are implemented upstream of this call.
     *
     * @param requester - login or apikey of the requester
     * @param body - request body containing topic and content
     * @param req - http request for tracing (IP...) optional
     * @throws ITParseException - when the content is invalid
     * @throws ITRightException - when the requester has not the right to create a ticket
     * @throws ITNotFoundException - when a referenced entity is not found (rare for creation)
     */
    public PrivTicket createTicket(
            String requester,
            PrivTicketCreationBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate inputs are present and of expected type
        if ( body == null ) {
            log.warn("[tickets] Ticket creation called with null body by {}", requester);
            throw new ITParseException("ticket-creation-body-empty");
        }

        // Basic content validation
        if ( body.getTopic() == null || body.getTopic().trim().length() < 5 ) {
            throw new ITParseException("ticket-creation-content-too-short");
        }

        if ( body.getContent() == null || body.getContent().trim().length() < 5 ) {
            throw new ITParseException("ticket-creation-content-too-short");
        }

        // Reject obvious HTML/script injection inside markdown
        if ( body.getContent().matches("(?s).*<\\s*script\\b.*>.*") || body.getContent().matches("(?s).*<[^>]+>.*") ) {
            log.warn("[tickets] Ticket content contains HTML/script tags - possible injection by {}", requester);
            throw new ITParseException("ticket-content-invalid-markdown");
        }
        if ( body.getTopic().matches("(?s).*<\\s*script\\b.*>.*") || body.getTopic().matches("(?s).*<[^>]+>.*") ) {
            log.warn("[tickets] Ticket content contains HTML/script tags - possible injection by {}", requester);
            throw new ITParseException("ticket-content-invalid-markdown");
        }

        // -----------------------------------------------------------
        // Sanitize Markdown content
        Parser parser = Parser.builder().build();
        Node _topic = parser.parse(body.getTopic());
        Node _content = parser.parse(body.getContent());
        _topic.accept(new myAbstractMarkdownVisitor());
        _content.accept(new myAbstractMarkdownVisitor());

        MarkdownRenderer renderer = MarkdownRenderer.builder().build();
        String topic = renderer.render(_topic).trim();
        String content = renderer.render(_content).trim();

        TextContentRenderer text = TextContentRenderer.builder().build();
        String topicText = text.render(_topic).trim();

        PrivTicket _tick = new PrivTicket();
        _tick.setTopic(topic);
        _tick.setContent(content);
        _tick.setTechContext(body.getTechContext());
        _tick.setCreationMs(Now.NowUtcMs());
        _tick.setClosedMs(0);
        _tick.setStatus(PrivTicketStatus.OPEN);
        _tick.setLlmDescription("");
        _tick.setContext(new ArrayList<>());
        _tick.setPriority(PrivTicketPriority.LOW);
        _tick.setAssignedTo(null);
        _tick.setDirectAccessToken(RandomString.getUUIDString());

        if ( body.getContext() != null && ! body.getContext().isEmpty() ) {
            for (CustomField cf : body.getContext()) {
                if ( cf.getName() != null && ! cf.getName().isEmpty()
                  && cf.getValue() != null && ! cf.getValue().isEmpty() ){
                    _tick.getContext().add(cf);
                }
            }
        }

        // Case of anonymous requester
        // Security verification comes earlier
        if ( requester == null ) {
            // Anonymous ticket creation (contact form)

            if ( !ticketsConfig.isTicketsAllowPublicCreation() ) {
                throw new ITRightException("tickets-creation-anonymous-not-allowed");
            }

            if (    body.getEmail() != null && !body.getEmail().isEmpty()
                 && Tools.isValidEmailSyntax(body.getEmail())
                 && Tools.isAcceptedEmailSyntax(body.getEmail(),ticketsConfig.getTicketsPublicCreationEmailFilters())
            ) {
                if ( ticketsConfig.isTicketsAllowAnonymousView() ) {
                    _tick.setDirectAccessTokenExpiryMs(Now.NowUtcMs()+ticketsConfig.getTicketsAnonymousViewKeyExpiration()*1000);
                } else {
                    // immediate expiration of the key
                    _tick.setDirectAccessTokenExpiryMs(0);
                }
                // Now we need to store & protect the user email
                _tick.setUserLogin("email_"+EncryptionHelper.encrypt(
                        body.getEmail(),
                        ticketsConfig.getTicketsAnonymousEncryptionIv(),
                        commonConfig.getEncryptionKey()
                ));

            } else {
                log.debug("[tickets] Anonymous ticket creation with invalid email from {}", Tools.getRemoteIp(req));
                throw new ITRightException("tickets-creation-anonymous-invalid-email");
            }

        } else {
            // Normal ticket creation by authenticated user

            try {
                User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
                if (ticketsConfig.isTicketsAllowPublicView()) {
                    _tick.setDirectAccessTokenExpiryMs(Now.NowUtcMs() + ticketsConfig.getTicketsPublicViewKeyExpiration() * 1000);
                } else {
                    // immediate expiration of the key
                    _tick.setDirectAccessTokenExpiryMs(0);
                }
                _tick.setUserLogin(u.getLogin());
            } catch (ITNotFoundException e) {
                throw new ITRightException("tickets-creation-user-not-found");
            }
        }

        // Persist ticket
        PrivTicket saved = privTicketRepository.save(_tick);
        this.fakeTicketId = saved.getId()+1;

        // Inform ticket manager about this new ticket
        if ( !ticketsConfig.getTicketsManagerEmail().isEmpty() ) {
            Locale locale = Locale.forLanguageTag(commonConfig.getCommonLangDefault());
            Object[] argsSub = { commonConfig.getCommonServiceName() };
            String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.creation.subject", argsSub, locale);
            Object[] argsBody = { ""+saved.getId(), topicText };
            String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.creation.body", argsBody, locale);
            emailTools.send(ticketsConfig.getTicketsManagerEmail(), _body, _subject, commonConfig.getCommonMailSender());
        }

        return saved;

    }

    /**
     * Stupid function to return a fake ticket id that looks a beat viable
     * @return
     */
    public long getNextFakeTicketId() {
        this.fakeTicketId += (long)(Math.random() * 3) + 1;
        return this.fakeTicketId;
    }

    // =====================================================================================================
    // FRONT-END API / Ticket Creation ( public )
    // =====================================================================================================

    /**
     * This function allows creation of a public ticket by an anonymous user using an email address.
     *
     * It acts as an anti-spam mechanism that filters ticket creation requests. In principle,
     * the function is called first to obtain a confirmation code returned in the API response body
     * (in PrivTicketCreationResponseItf). If the request body contains a confirmation code, the code
     * is validated and the ticket is created; otherwise, a random ticket Id is returned as if the
     * operation succeeded but no creation is performed.
     * When the code is valid, creation is delegated to the standard createTicket function.
     *
     * In the first pass, the confirmation code is computed by hashing the title, email, a hash derived
     * from the configuration key `ticket.public.creation.salt`, and the current 30-second timeslot.
     * The result is reduced to an 8-char string.
     * During verification in the second phase, the code is checked using the same method but also
     * allowing slot -1 to provide a small time tolerance.
     *
     * In the first phase, we also verify that the email is valid and not filtered (as in createTicket),
     * and we check that the title or content do not contain forbidden words defined by a list of regexes
     * configurable via `ticket.public.content.filters`.
     *
     * ITParseException will conduct to an information to the requestor
     * ITRightException will conduct to a acceptation for the requestor
     *
     * @param body
     * @param req
     * @param slotDurationMs - define the slot duration in milliseconds (30 seconds typical) for token validity mostly for testing purpose
     * @return
     * @throws ITParseException
     * @throws ITRightException
     * @throws ITNotFoundException
     */
    public PrivTicketCreationResponseItf createPublicTicket(
            PrivTicketCreationBody body,
            HttpServletRequest req,
            long slotDurationMs
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate body presence
        if ( body == null ) {
            throw new ITParseException("ticket-creation-body-empty");
        }

        // Basic checks (reuse createTicket rules for topic/content length)
        if ( body.getTopic() == null || body.getTopic().trim().length() < 5 ) {
            throw new ITParseException("ticket-creation-content-too-short");
        }
        if ( body.getContent() == null || body.getContent().trim().length() < 5 ) {
            throw new ITParseException("ticket-creation-content-too-short");
        }

        // Email must be present for public creation
        if ( body.getEmail() == null || body.getEmail().isEmpty() || !Tools.isValidEmailSyntax(body.getEmail()) ) {
            log.debug("[tickets] Public ticket creation without / invalid email from {}", Tools.getRemoteIp(req));
            throw new ITParseException("ticket-creation-public-email-missing-invalid");
        }

        // Validate email syntax and filters
        if (  !Tools.isAcceptedEmailSyntax(body.getEmail(), ticketsConfig.getTicketsPublicCreationEmailFilters()) ) {
            log.debug("[tickets] Public ticket creation with invalid/filtered email {} from {}", body.getEmail(), Tools.getRemoteIp(req));
            throw new ITRightException("tickets-creation-anonymous-invalid-email");
        }

        // Check content against public content filters
        if (    !Tools.isAcceptedStringSyntax(body.getTopic(),ticketsConfig.getTicketAnonymousContentFilters())
             || !Tools.isAcceptedStringSyntax(body.getContent(),ticketsConfig.getTicketAnonymousContentFilters())
        ){
            throw new ITRightException("tickets-creation-anonymous-invalid-content");
        }

        // Prepare response object
        PrivTicketCreationResponseItf resp = new PrivTicketCreationResponseItf();

        // Compute 30-second slot based OTP-like confirmation code
        long slot = Now.NowUtcMs() / slotDurationMs;
        final String salt = ticketsConfig.getTicketAnonymousHashSalt();

        // Helper to compute code for a given slot of time
        java.util.function.LongFunction<String> computeCodeForSlot = (long s) -> {
            String input = body.getTopic().trim() + "|" + body.getContent().trim() + "|" + salt + "|" + s;
            String hex = EncryptionHelper.hashSha256(input);
            return hex.substring(0, Math.min(8, hex.length()));
        };

        // If caller provided a confirmation code, validate it
        if ( body.getConfirmationCode() != null && !body.getConfirmationCode().isBlank() ) {
            String expected0 = computeCodeForSlot.apply(slot);
            String expected1 = computeCodeForSlot.apply(slot - 1);
            if ( body.getConfirmationCode().equalsIgnoreCase(expected0) || body.getConfirmationCode().equalsIgnoreCase(expected1) ) {
                // Code validated -> create ticket as anonymous
                PrivTicket created = createTicket(null, body, req);
                resp.setTicketId(created.getId());
                resp.setConfirmationCode("");
                log.debug("[tickets] Public ticket created with id {} from {}", created.getId(), Tools.getRemoteIp(req));
                return resp;
            } else {
                log.warn("[tickets] Public ticket creation with invalid confirmation code from {}", Tools.getRemoteIp(req));
                throw new ITRightException("ticket-public-confirmation-invalid");
            }
        }

        // No code provided -> return a confirmation code to the caller without creating the ticket
        String code = computeCodeForSlot.apply(slot);
        resp.setTicketId(0);
        resp.setConfirmationCode(code);
        return resp;
    }


    // =====================================================================================================
    // Find Tickets
    // =====================================================================================================

    public PrivTicket getTicketById(long ticketId) throws ITNotFoundException {
        return privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));
    }

    /**
     * List the tickets owned by the requester. When closedAsWell is true, closed tickets are included.
     * This is just a summary list without messages and content.
     *
     * @param requester
     * @param closedAsWell
     * @param request
     * @return
     */
    public List<PrivTicketAbstractResponseItf> listTickets(
            String requester,
            boolean closedAsWell,
            HttpServletRequest request
    ) throws ITParseException, ITRightException {

        ArrayList<String> status = new ArrayList<>();
        status.add(PrivTicketStatus.OPEN.name());
        status.add(PrivTicketStatus.RESP_PENDING.name());
        if ( closedAsWell ) {
            status.add(PrivTicketStatus.CLOSED.name());
            status.add(PrivTicketStatus.CLOSED_KB.name());
        }
        List<PrivTicket> tickets = privTicketRepository.findByUserLoginAndStatusInOrderByIdDesc(requester,status);

        ArrayList<PrivTicketAbstractResponseItf> response = new ArrayList<>();
        for ( PrivTicket t : tickets ) {
            PrivTicketAbstractResponseItf tick = PrivTicketAbstractResponseItf.initFromTicket(t);
            response.add(tick);
        }
        return response;
    }



    // =====================================================================================================
    // Hard delete ticket & cascade messages
    // =====================================================================================================

    public void hardDeleteTicketCascadeMessages(long ticketId) throws ITNotFoundException {
        PrivTicket t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));
        // Delete messages first
        privTicketMessageRepository.deleteByTicketId(t.getId());
        // Delete ticket
        privTicketRepository.delete(t);
    }



}
