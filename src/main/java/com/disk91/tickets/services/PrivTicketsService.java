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

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.*;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.tickets.api.interfaces.*;
import com.disk91.tickets.api.interfaces.sub.PrivSupportMessageContent;
import com.disk91.tickets.config.ActionCatalog;
import com.disk91.tickets.config.PrivTicketsMessages;
import com.disk91.tickets.config.TicketsConfig;
import com.disk91.tickets.pdb.entities.PrivTicketMessage;
import com.disk91.tickets.pdb.repositories.PrivTicketMessageRepository;
import com.disk91.tickets.pdb.repositories.PrivTicketRepository;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UsersRolesCache;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.markdown.MarkdownRenderer;
import org.commonmark.renderer.text.TextContentRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import com.disk91.tickets.pdb.entities.sub.PrivTicketPriority;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import jakarta.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    protected final DiscordTools discordTools;
    protected final PrivTicketsMessages privTicketsMessages;
    protected final AuditIntegration auditIntegration;
    protected final PrivTicketsKBService privTicketsKBService;

    // when we want to return to anonymous user a fake ticket id let's have a system to make it real a bit...
    protected long fakeTicketId = 625;

    public PrivTicketsService(
            UserCommon _userCommon,
            CommonConfig _commonConfig,
            PrivTicketRepository _privTicketRepository,
            PrivTicketMessageRepository _privTicketMessageRepository,
            TicketsConfig _ticketsConfig,
            EmailTools _emailTools,
            DiscordTools _discordTools,
            PrivTicketsMessages _privTicketsMessages,
            AuditIntegration _auditIntegration,
            PrivTicketsKBService _privTicketsKBService
    ) {
        this.userCommon = _userCommon;
        this.commonConfig = _commonConfig;
        this.privTicketRepository = _privTicketRepository;
        this.privTicketMessageRepository = _privTicketMessageRepository;
        this.ticketsConfig = _ticketsConfig;
        this.emailTools = _emailTools;
        this.discordTools = _discordTools;
        this.privTicketsMessages = _privTicketsMessages;
        this.auditIntegration = _auditIntegration;
        this.privTicketsKBService = _privTicketsKBService;
    }


    // =====================================================================================================
    // FRONT-END API / Ticket Creation ( not public )
    // =====================================================================================================

    protected static class myAbstractMarkdownVisitor extends org.commonmark.node.AbstractVisitor {

        protected String baseUrl;
        myAbstractMarkdownVisitor(String _baseUrl) {
            super();
            this.baseUrl = _baseUrl;
        }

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
                // @TODO - unclear why we have a \ at the end of the line in this case
                String alt = extractText(image);
                String text = "[image: " + alt + "][" + destination + "]";
                Text replacement = new Text(text);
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
         * Validate allowed URL schemes for Markdown links and images
         *
         * @param url - URL to validate
         * @return true if allowed
         */
        private boolean isAllowedUrl(String url) {
            // Reject empty or suspicious URLs
            if (url == null || url.isBlank()) return false;
            String lower = url.toLowerCase(Locale.ROOT);
            // Allow only safe schemes and specific domains
            return lower.startsWith(baseUrl + "/files/1.0/");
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
            throw new ITParseException("tickets-creation-body-empty");
        }

        // Basic content validation
        if ( body.getTopic() == null || body.getTopic().trim().length() < 5 ) {
            throw new ITParseException("tickets-creation-content-too-short");
        }

        if ( body.getContent() == null || body.getContent().trim().length() < 5 ) {
            throw new ITParseException("tickets-creation-content-too-short");
        }

        // Reject obvious HTML/script injection inside markdown
        if ( body.getContent().matches("(?s).*<\\s*script\\b.*>.*") || body.getContent().matches("(?s).*<[^>]+>.*") ) {
            log.warn("[tickets] Ticket content contains HTML/script tags - possible injection by {}", requester);
            throw new ITParseException("tickets-content-invalid-markdown");
        }
        if ( body.getTopic().matches("(?s).*<\\s*script\\b.*>.*") || body.getTopic().matches("(?s).*<[^>]+>.*") ) {
            log.warn("[tickets] Ticket content contains HTML/script tags - possible injection by {}", requester);
            throw new ITParseException("tickets-content-invalid-markdown");
        }

        // -----------------------------------------------------------
        // Sanitize Markdown content
        Parser parser = Parser.builder().build();
        Node _topic = parser.parse(body.getTopic());
        Node _content = parser.parse(body.getContent());
        _topic.accept(new myAbstractMarkdownVisitor(commonConfig.getCommonServiceBackBaseUrl()));
        _content.accept(new myAbstractMarkdownVisitor(commonConfig.getCommonServiceBackBaseUrl()));

        // To store as Markdown
        MarkdownRenderer renderer = MarkdownRenderer.builder().build();
        String topic = renderer.render(_topic).trim();
        String content = renderer.render(_content).trim();

        // To post in email later
        TextContentRenderer text = TextContentRenderer.builder().build();
        String topicText = obfuscateTicketContentPersonalData(this.encryptTicketContentPersonalData(text.render(_topic).trim()));
        String contentText = obfuscateTicketContentPersonalData(this.encryptTicketContentPersonalData(text.render(_content).trim()));

        PrivTicket _tick = new PrivTicket();
        _tick.setTopic(this.encryptTicketContentPersonalData(topic));
        _tick.setContent(this.encryptTicketContentPersonalData(content));
        _tick.setTechContext(body.getTechContext());
        _tick.setCreationMs(Now.NowUtcMs());
        _tick.setClosedMs(0);
        _tick.setStatus(PrivTicketStatus.OPEN);
        _tick.setLlmDescription("");
        _tick.setContext(new ArrayList<>());
        _tick.setPriority(PrivTicketPriority.LOW);
        _tick.setAssignedTo(null);
        _tick.setDirectAccessToken(RandomString.getUUIDString());
        _tick.setFaqEligible(false);
        _tick.setFaqPublic(false);
        _tick.setAdminPending(true);
        _tick.setUserPending(false);

        if ( body.getContext() != null && ! body.getContext().isEmpty() ) {
            for (CustomField cf : body.getContext()) {
                if ( cf.getName() != null && ! cf.getName().isEmpty()
                  && cf.getValue() != null && ! cf.getValue().isEmpty() ){
                    if ( cf.getName().length() <= 256 && cf.getValue().length() <= 16*1024 ) {
                        _tick.getContext().add(cf);
                    }
                }
            }
        }

        // Case of anonymous requester
        // Security verification comes earlier
        boolean reportCreation = true;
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
                if ( u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER) ) {
                    _tick.setUserPending(false);
                    _tick.setLlmDescription(body.getLlmContent());
                    _tick.setFaqEligible(body.isFaqEligible());
                    _tick.setFaqPublic(body.isFaqPublic());
                    if ( _tick.isFaqEligible() ) {
                        // FAQ ticket created by support staff - close with KB status set by default
                        _tick.setStatus(PrivTicketStatus.CLOSED_KB);
                        _tick.setClosedMs(Now.NowUtcMs());
                        _tick.setAdminPending(false);
                    }
                    reportCreation = false; // no need to report to support staff
                }
            } catch (ITNotFoundException e) {
                throw new ITRightException("tickets-creation-user-not-found");
            }
        }

        // Persist ticket
        PrivTicket saved = privTicketRepository.save(_tick);
        this.fakeTicketId = saved.getId()+1;

        // If eligible for KB, create the KB entry right now
        privTicketsKBService.processOneTicket(saved);


        // Inform ticket manager about this new ticket
        if ( reportCreation && !ticketsConfig.getTicketsManagerEmail().isEmpty() ) {
            Locale locale = Locale.forLanguageTag(commonConfig.getCommonLangDefault());
            Object[] argsSub = { commonConfig.getCommonServiceName() };
            String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.creation.subject", argsSub, locale);
            Object[] argsBody = { ""+saved.getId(), topicText };
            String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.creation.body", argsBody, locale);
            emailTools.send(ticketsConfig.getTicketsManagerEmail(), _body, _subject, commonConfig.getCommonMailSender());
        }
        // Discord message
        if ( reportCreation && !ticketsConfig.getTicketsDiscordWebhookUrl().isEmpty() ) {
            Locale locale = Locale.forLanguageTag(commonConfig.getCommonLangDefault());
            Object[] argsSub = { saved.getId() };
            String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.creation.subject", argsSub, locale);
            Object[] argsBody = { topicText, contentText.substring(0,Math.min(contentText.length(), 300))  };
            String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.creation.body", argsBody, locale);
            discordTools.send(
                    "📩",
                    0x2ab04e,
                    privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.creation.linkTitle", null, locale),
                    commonConfig.getCommonServiceFrontBaseUrl()+ticketsConfig.getTicketSupportResponseLink(""+saved.getId()),
                    privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.creation.linkText", null, locale),
                    ticketsConfig.getTicketsDiscordWebhookUrl(),
                    _body,
                    _subject,
                    ""
            );
        }

        return saved;

    }


    /**
     * Add a response to a ticket, for internal use, cover the different cases
     *
     * We will add a message to a ticket; if the user is known, depending on their rights, we will verify whether they can modify the ticket.
     * If the user is anonymous, they must have provided the authentication key and it must still be valid.
     * If the user has admin rights, they can respond to any ticket.
     * These responses will trigger dissemination of the information to the appropriate rights-holders so it can be tracked and processed.
     * The response-pending flag is updated depending on who replies.
     *
     * @param requester - login or apikey of the requester
     * @param body - request body containing topic and content
     * @param req - http request for tracing (IP...) optional
     * @throws ITParseException - when the content is invalid
     * @throws ITRightException - when the requester has not the right to create a ticket
     * @throws ITNotFoundException - when a referenced entity is not found (rare for creation)
     */
    public PrivTicket addMessageOrClose(
            String requester,
            PrivTicketUserMessageBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate inputs are present and of expected type
        if ( body == null ) {
            log.warn("[tickets] Ticket update called with null body by {}", requester);
            throw new ITParseException("tickets-creation-body-empty");
        }

        // Make sure we have a content, but we can also jut close the ticket
        if ( body.getContent() == null || body.getContent().trim().length() < 5 ) {
            if ( !body.isCloseTicket() ) throw new ITParseException("tickets-creation-content-too-short");
        }

        // Reject obvious HTML/script injection inside markdown
        if ( body.getContent().matches("(?s).*<\\s*script\\b.*>.*") || body.getContent().matches("(?s).*<[^>]+>.*") ) {
            log.warn("[tickets] Ticket content contains HTML/script tags - possible injection by {}", requester);
            throw new ITParseException("tickets-content-invalid-markdown");
        }

        // Reject if the user right are not valid ( ROLE_SUPPORT_USER already verified upstream - if not anonymous )
        PrivTicket ticket = this.getTicketById(body.getId()); // will throw ITNotFoundException if not found
        boolean authorized = false;
        boolean isAdmin = false;

        // Check User Ticket still here
        User ticketOwner = (ticket.getUserLogin().startsWith("email_"))?null:userCommon.getUser(ticket.getUserLogin()); // throws ITNotFoundException if not found
        if ( ticketOwner != null && !ticketOwner.isActive() ) throw new ITRightException("tickets-update-user-is-inactive");

        // case 1 - anonymous user
        if ( requester == null && body.getAuthKey() != null && body.getAuthKey().compareTo(ticket.getDirectAccessToken()) == 0 && ticket.getDirectAccessTokenExpiryMs() > Now.NowUtcMs() ) {
            authorized = true;
        } else
        // case 2 - ticket owner
        if ( requester != null && requester.equals(ticket.getUserLogin()) ) {
            // verification
            try {
                User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
                authorized = true;
            } catch (ITNotFoundException e) { throw new ITRightException("tickets-ticket-access-denied"); }
        } else
        // case 3 - the user is support staff
        if ( requester != null ) {
            try {
                User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
                if ( u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER) ) {
                    authorized = true;
                    isAdmin = true;
                }
            } catch (ITNotFoundException e) { throw new ITRightException("tickets-ticket-access-denied"); }
        }
        if ( !authorized ) throw new ITRightException("tickets-ticket-access-denied");

        // -- user access is authorized for this ticket now

        // -----------------------------------------------------------
        // If close only - no response
        if ( body.isCloseTicket() ) {
            // close it
            if ( isAdmin && body.isCloseKb() ) {
                ticket.setStatus(PrivTicketStatus.CLOSED_KB);
            } else {
                ticket.setStatus(PrivTicketStatus.CLOSED);
            }
            ticket.setClosedMs(Now.NowUtcMs());
            ticket.setAdminPending(false);
            ticket.setUserPending(false);
            if ( body.getContent() == null || body.getContent().isEmpty() ) {
                privTicketRepository.save(ticket);
                return ticket;
            }
        } else {
            // Update the pending flags
            if (isAdmin) {
                ticket.setUserPending(true);
                ticket.setAdminPending(false);
                ticket.setStatus(PrivTicketStatus.RESP_PENDING);
            } else {
                ticket.setUserPending(false);
                ticket.setAdminPending(true);
                ticket.setStatus(PrivTicketStatus.RESP_PENDING);
            }
        }
        // --- We have a new message to add ( not just closing, but closing still possible )
        if (ticketsConfig.isTicketsAllowPublicView()) {
            ticket.setDirectAccessToken(RandomString.getUUIDString()); // update the access key
            ticket.setDirectAccessTokenExpiryMs(Now.NowUtcMs()+ticketsConfig.getTicketsPublicViewKeyExpiration() * 1000);
        }
        privTicketRepository.save(ticket);

        // -----------------------------------------------------------
        // Sanitize Markdown content
        Parser parser = Parser.builder().build();
        Node _content = parser.parse(body.getContent());
        _content.accept(new myAbstractMarkdownVisitor(commonConfig.getCommonServiceBackBaseUrl()));

        MarkdownRenderer renderer = MarkdownRenderer.builder().build();
        String content = renderer.render(_content).trim();
        TextContentRenderer text = TextContentRenderer.builder().build();
        String contentText = text.render(_content).trim(); // to send by email later
        contentText = obfuscateTicketContentPersonalData(this.encryptTicketContentPersonalData(contentText));

        // ---------------------------------------------------------
        // Create the new Message

        PrivTicketMessage message = new PrivTicketMessage();
        message.setTicketId(ticket.getId());
        if (requester == null) {
            message.setResponderLogin("email_"); // no need to copy ticket email
        } else {
            message.setResponderLogin(requester);
        }
        message.setCreationMs(Now.NowUtcMs());
        message.setContent(this.encryptTicketContentPersonalData(content));
        message.setLlmDescription("");
        if ( isAdmin && body.getAdminContent() != null && ! body.getAdminContent().isEmpty() ) {
            message.setLlmDescription(body.getAdminContent());
        }
        privTicketMessageRepository.save(message);

        // ---------------------------------------------------------
        // Publish the notifications

        String publicUrl = ticketsConfig.getTicketAnonymousResponseLink(""+ticket.getId(), ticket.getDirectAccessToken());
        if ( !publicUrl.startsWith("http") )  publicUrl = commonConfig.getCommonServiceFrontBaseUrl() + publicUrl;

        Object[] argsSub = {
                commonConfig.getCommonServiceName(),    // service name
                ""+ticket.getId(),                      // ticket id
                ticket.getTopic(),                      // ticket topic
                contentText,                            // message content cleaned
                publicUrl                               // public link for anonymous responses
        };
        if ( isAdmin ) {
            // Tell the ticket owner about the response
            if (ticketOwner == null) {
                // This is an anonymous ticket - we need to decrypt the email
                if ( ticketsConfig.isTicketsAllowAnonymousView() ) {
                    Locale locale = Locale.forLanguageTag(commonConfig.getCommonLangDefault());
                    String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.anon.update.subject", argsSub, locale);
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.anon.update.body", argsSub, locale);
                    String email = EncryptionHelper.decrypt(
                            ticket.getUserLogin().substring(6),
                            ticketsConfig.getTicketsAnonymousEncryptionIv(),
                            commonConfig.getEncryptionKey()
                    );
                    if (email != null && email.contains("@")) {
                        emailTools.send(email, _body, _subject, commonConfig.getCommonMailSender());
                    } else {
                        log.error("[tickets] Cannot send ticket update email to anonymous ticket id {} - invalid decrypted email", ticket.getId());
                    }
                }
            } else {
                // Send message to user
                if ( ticketOwner.isPersonalDataAccessible() && ticketsConfig.isTicketsEmailUserUpdate() ) {
                    Locale locale = Locale.forLanguageTag(ticketOwner.getLanguage());
                    String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.user.update.subject", argsSub, locale);
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.user.update.body", argsSub, locale);
                    ticketOwner.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                    emailTools.send(ticketOwner.getEncEmail(), _body, _subject, commonConfig.getCommonMailSender());
                    ticketOwner.cleanKeys();
                }
            }
        } else {
            // Tell the support staff about the new message
            Locale locale = Locale.forLanguageTag(commonConfig.getCommonLangDefault());
            if ( !ticketsConfig.getTicketsManagerEmail().isEmpty() ) {
                if ( body.isCloseTicket() ) {
                    String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.admin.close.subject", argsSub, locale);
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.admin.close.body", argsSub, locale);
                    emailTools.send(ticketsConfig.getTicketsManagerEmail(), _body, _subject, commonConfig.getCommonMailSender());
                } else {
                    String _subject = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.admin.update.subject", argsSub, locale);
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.admin.update.body", argsSub, locale);
                    emailTools.send(ticketsConfig.getTicketsManagerEmail(), _body, _subject, commonConfig.getCommonMailSender());
                }
            }
            // Discord message
            if ( !ticketsConfig.getTicketsDiscordWebhookUrl().isEmpty() ) {
                if ( body.isCloseTicket() ) {
                    Object[] argsClSub = {"" + ticket.getId()};
                    String _title = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.close.subject", argsClSub, locale);
                    Object[] argsClBody = {contentText.substring(0, Math.min(contentText.length(), 300))};
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.close.body", argsClBody, locale);
                    discordTools.send(
                            "📩",
                            0x2ab04e,
                            privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.close.linkTitle", null, locale),
                            commonConfig.getCommonServiceFrontBaseUrl() + ticketsConfig.getTicketSupportResponseLink("" + ticket.getId()),
                            privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.close.linkText", null, locale),
                            ticketsConfig.getTicketsDiscordWebhookUrl(),
                            _body,
                            _title,
                            ""
                    );
                } else {
                    Object[] argsClSub = {"" + ticket.getId()};
                    String _title = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.update.subject", argsClSub, locale);
                    Object[] argsClBody = {contentText.substring(0, Math.min(contentText.length(), 300))};
                    String _body = privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.update.body", argsClBody, locale);
                    discordTools.send(
                            "📩",
                            0x2ab04e,
                            privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.update.linkTitle", null, locale),
                            commonConfig.getCommonServiceFrontBaseUrl() + ticketsConfig.getTicketSupportResponseLink("" + ticket.getId()),
                            privTicketsMessages.messageTicketSource().getMessage("tickets.messages.discord.update.linkText", null, locale),
                            ticketsConfig.getTicketsDiscordWebhookUrl(),
                            _body,
                            _title,
                            ""
                    );
                }
            }
        }

        // If eligible for KB, create the KB entry right now
        privTicketsKBService.processOneTicket(ticket);

        return ticket;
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
            throw new ITParseException("tickets-creation-body-empty");
        }

        // Basic checks (reuse createTicket rules for topic/content length)
        if ( body.getTopic() == null || body.getTopic().trim().length() < 5 ) {
            throw new ITParseException("tickets-creation-content-too-short");
        }
        if ( body.getContent() == null || body.getContent().trim().length() < 5 ) {
            throw new ITParseException("tickets-creation-content-too-short");
        }

        // Email must be present for public creation
        if ( body.getEmail() == null || body.getEmail().isEmpty() || !Tools.isValidEmailSyntax(body.getEmail()) ) {
            log.debug("[tickets] Public ticket creation without / invalid email from {}", Tools.getRemoteIp(req));
            throw new ITParseException("tickets-creation-public-email-missing-invalid");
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
                throw new ITRightException("tickets-public-confirmation-invalid");
            }
        }

        // No code provided -> return a confirmation code to the caller without creating the ticket
        String code = computeCodeForSlot.apply(slot);
        resp.setTicketId(0);
        resp.setConfirmationCode(code);
        return resp;
    }


    // =====================================================================================================
    // FRONT-END API / Ticket Modification (add message / close )
    // =====================================================================================================

    /**
     * Encrypt a ticket content personal data:
     * A string is given to the function and all occurrences of ~~ xxx ~~ are encrypted using the standard
     * encryption method with common encryption key and ticket service IV. The encrypted payload is written
     * in between ~~ ~~ markers with a header enc_charnum_encrypted. so for ~~lorem ipsum~~ we will have
     * ~~enc_11_abcd1234...~~ charnum is the number of char of the plain payload.
     *
     * EncryptionHelper.encrypt(
     *                         subStrings,
     *                         ticketsConfig.getTicketsAnonymousEncryptionIv(),
     *                         commonConfig.getEncryptionKey()
     *                 ));
     */
     public String encryptTicketContentPersonalData(String content) throws ITParseException {
         if (content == null) return "";
         String patternString = "~~(.*?)~~";
         Pattern pattern = Pattern.compile(patternString);
         Matcher matcher = pattern.matcher(content);
         StringBuffer sb = new StringBuffer();
         while (matcher.find()) {
             String subString = matcher.group(1);
             String encrypted = EncryptionHelper.encrypt(
                     subString,
                     ticketsConfig.getTicketsAnonymousEncryptionIv(),
                     commonConfig.getEncryptionKey()
             );
             String replacement = "~~enc_" + subString.length() + "_" + encrypted + "~~";
             matcher.appendReplacement(sb, replacement);
         }
         matcher.appendTail(sb);
         return sb.toString();
     }

    /**
     * Decrypt a ticket content personal data:
     * A string is given to the function and all occurrences of ~~enc_charnum_encrypted~~ are decrypted using the standard
     * decryption method with common encryption key and ticket service IV. The decrypted payload is written
     * in between ~~ ~~ markers so for ~~enc_11_abcd1234...~~ we will have ~~lorem ipsum~~ charnum is the number of char of the plain payload.
     */
    public String decryptTicketContentPersonalData(String content) throws ITParseException {
        if (content == null) return "";
        String patternString = "~~enc_(\\d+)_(.*?)~~";
        Pattern pattern = Pattern.compile(patternString);
        Matcher matcher = pattern.matcher(content);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String charNumStr = matcher.group(1);
            String encrypted = matcher.group(2);
            String decrypted = EncryptionHelper.decrypt(
                    encrypted,
                    ticketsConfig.getTicketsAnonymousEncryptionIv(),
                    commonConfig.getEncryptionKey()
            );
            String replacement = "~~" + decrypted + "~~";
            matcher.appendReplacement(sb, replacement);
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Get obfuscated ticket content to display to the end user without personal data but **** instead
     * when we have ~~enc_charnum_encrypted~~ we replace by ~~**********~~ with charnum same number of *
     * if the chain does not match "enc_" keep it unchanged
     */
    public static String obfuscateTicketContentPersonalData(String content) throws ITParseException {
        if  (content == null) return "";
        String patternString = "~~enc_(\\d+)_(.*?)~~";
        Pattern pattern = Pattern.compile(patternString);
        Matcher matcher = pattern.matcher(content);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String charNumStr = matcher.group(1);
            int charNum = Integer.parseInt(charNumStr);
            StringBuilder stars = new StringBuilder();
            for (int i = 0; i < charNum; i++) {
                stars.append("*");
            }
            String replacement = "~~" + stars.toString() + "~~";
            matcher.appendReplacement(sb, replacement);
        }
        matcher.appendTail(sb);
        return sb.toString();
    }


    /**
     * The support manager is allowed to modify an existing ticket created by any user. A trace of modifications is kept.
     * in the audit system (but modification are not traced).
     * There are quick modification concerning topic & content and full that can touch all the fields.
     *
     * The role ROLE_SUPPORT_MANAGER is required to call this function and verified upstream.
     *
     * @param requester
     * @param body
     * @param request
     * @throws ITParseException
     * @throws ITRightException
     */
    public void managerUpdateTicket(
            String requester,
            PrivTicketUpdateBody body,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate inputs are present and of expected type
        if ( body == null ) {
            log.warn("[tickets] Ticket update called with null body by {}", requester);
            throw new ITParseException("tickets-update-body-empty");
        }

        // Get the ticket - throw ITNotFoundException if not found
        PrivTicket ticket = this.getTicketById(body.getId());

        String encTopic = (body.getTopic() != null)?this.encryptTicketContentPersonalData(body.getTopic()):"";
        String encContent = (body.getContent() != null)?this.encryptTicketContentPersonalData(body.getContent()):"";

        // Update fields if present
        boolean changed = false;
        if ( !encTopic.isEmpty() && !encTopic.equals(ticket.getTopic()) ) {
            ticket.setTopic(encTopic);
            changed = true;
        }

        if ( !encContent.isEmpty() && !encContent.equals(ticket.getContent()) ) {
            ticket.setContent(encContent);
            changed = true;
        }

        if ( body.isQuickUpdate() ) {
            // quick update only topic & content
            if ( changed ) {
                privTicketRepository.save(ticket);

                // add a trace of this action in the Audit Log
                auditIntegration.auditLog(
                    ModuleCatalog.Modules.TICKETS,
                    ActionCatalog.getActionName(ActionCatalog.Actions.TICKET_QUICK_UPDATE),
                    requester,
                    "Support manager update ticket id #{0}",
                    new String[]{""+body.getId()}
                );

                // If eligible for KB, create the KB entry right now
                privTicketsKBService.processOneTicket(ticket);
            }
            return;
        }

        // Update the rest of the ticket when full update
        String encContext = (body.getTechContext() != null)?this.encryptTicketContentPersonalData(body.getTechContext()):"";
        if ( !encContext.isEmpty() && !encContext.equals(ticket.getTechContext()) ) {
            ticket.setTechContext(encContext);
            changed = true;
        }
        if ( body.getLlmDescription() != null && !body.getLlmDescription().isEmpty() && !body.getLlmDescription().equals(ticket.getLlmDescription()) ) {
            ticket.setLlmDescription(body.getLlmDescription());
            changed = true;
        }
        if ( body.getPriority() != null && body.getPriority() != ticket.getPriority() ) {
            ticket.setPriority(body.getPriority());
            changed = true;
        }
        if (   (body.getAssignedTo() == null && ticket.getAssignedTo() != null )
            || (body.getAssignedTo() != null && ticket.getAssignedTo() == null )
            || (body.getAssignedTo() != null && !body.getAssignedTo().equals(ticket.getAssignedTo()) )
        ){
            ticket.setAssignedTo(body.getAssignedTo());
            changed = true;
        }

        if ( body.isFaqEligible() != ticket.isFaqEligible() ) {
            ticket.setFaqEligible(body.isFaqEligible());
            changed = true;
        }
        if ( body.isFaqPublic() != ticket.isFaqPublic() ) {
            ticket.setFaqPublic(body.isFaqPublic());
            changed = true;
        }

        if ( body.getStatus() != ticket.getStatus() ) {
            ticket.setStatus(body.getStatus());
            if ( body.getStatus() == PrivTicketStatus.CLOSED || body.getStatus() == PrivTicketStatus.CLOSED_KB ) {
                ticket.setClosedMs(Now.NowUtcMs());
            } else {
                ticket.setClosedMs(0);
            }
            changed = true;
        }

        // Test the context of the ticket for the presence of personal data and update the content with encrypted personal data if needed
        if ( body.getContext() != null && !body.getContext().isEmpty()) {
            // list context items and search for new
            for ( CustomField cf : body.getContext() ) {
                if ( cf.getName() == null || cf.getValue() == null ) throw new ITParseException("tickets-update-context-invalid-field");
                if ( cf.getName().length() > 256 || cf.getValue().length() > 16*1024 ) throw new ITParseException("tickets-update-context-invalid-field");

                CustomField f = ticket.getCustomFieldByName(cf.getName());
                if ( f == null ) {
                    // add new field
                    ticket.getContext().add(cf);
                    changed = true;
                } else {
                    if ( !cf.getValue().equals(f.getValue()) ) {
                        // update existing field (not cloned, same object)
                        f.setValue(cf.getValue());
                        changed = true;
                    }
                }
            }
            // list removed fields
            List<CustomField> toRemove = new ArrayList<>();
            for ( CustomField f : ticket.getContext() ) {
                boolean found = false;
                for ( CustomField cf : body.getContext() ) {
                    if ( cf.getName().equals(f.getName()) ) {
                        found = true;
                        break;
                    }
                }
                if ( !found ) {
                    toRemove.add(f);
                }
            }
            if ( !toRemove.isEmpty() ) {
                ticket.getContext().removeAll(toRemove);
                changed = true;
            }
        } else if ( ticket.getContext() != null && !ticket.getContext().isEmpty()) {
            // clear it
            ticket.setContext(new ArrayList<>());
            changed = true;
        }

        if ( changed ) {
            privTicketRepository.save(ticket);

            // Add a trace of this action in the Audit Log
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.TICKETS,
                    ActionCatalog.getActionName(ActionCatalog.Actions.TICKET_UPDATE),
                    requester,
                    "Support manager update ticket id #{0}",
                    new String[]{""+body.getId()}
            );

            // If eligible for KB, create the KB entry right now
            privTicketsKBService.processOneTicket(ticket);
        }
    }



    /**
     * The support manager is allowed to modify an existing message in a ticket created by any user. A trace of modifications is kept.
     * in the audit system (but modification are not traced).
     * There are quick modification concerning content and full that can touch all the fields.
     *
     * The role ROLE_SUPPORT_MANAGER is required to call this function and verified upstream.
     *
     * @param requester
     * @param body
     * @param request
     * @throws ITParseException
     * @throws ITRightException
     */
    public void managerUpdateTicketMessage(
            String requester,
            PrivTicketUpdateMessageBody body,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate inputs are present and of expected type
        if ( body == null ) {
            log.warn("[tickets] Ticket update called with null body by {}", requester);
            throw new ITParseException("tickets-update-body-empty");
        }

        // Get the ticket - throw ITNotFoundException if not found
        PrivTicket ticket = this.getTicketById(body.getId());

        // Get the message - throw ITNotFoundException if not found
        PrivTicketMessage message = privTicketMessageRepository.findById(body.getMessageId()).orElseThrow(()->new ITNotFoundException("tickets-ticket-message-not-found"));

        // Check coherence between ticket and message
        if ( message.getTicketId() != ticket.getId() ) {
            log.warn("[tickets] Ticket message {} does not belong to ticket {} - update denied for {}", body.getMessageId(), body.getId(), requester);
            throw new ITRightException("tickets-ticket-message-update-denied");
        }

        // Ticket & Message are valid - proceed to update
        boolean changed = false;
        String encContent = (body.getContent() != null)?this.encryptTicketContentPersonalData(body.getContent()):"";

        if ( !encContent.isEmpty() && !encContent.equals(message.getContent()) ) {
            message.setContent(encContent);
            changed = true;
        }

        if ( body.isWithLlmContent() ) {
            if ( body.getLlmContent() != null && !body.getLlmContent().isEmpty() && !body.getLlmContent().equals(message.getLlmDescription()) ) {
                message.setLlmDescription(body.getLlmContent());
                changed = true;
            }
        }

        if ( changed ) {
            privTicketMessageRepository.save(message);

            // add a trace of this action in the Audit Log
            auditIntegration.auditLog(
                ModuleCatalog.Modules.TICKETS,
                ActionCatalog.getActionName(ActionCatalog.Actions.MESSAGE_UPDATE),
                requester,
                "Support manager update message id  #{1} on ticket id #{0}",
                new String[]{""+body.getId(), ""+body.getMessageId()}
            );

            // If eligible for KB, create the KB entry right now
            privTicketsKBService.processOneTicket(ticket);
        }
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
            t.setTopic(obfuscateTicketContentPersonalData(t.getTopic()));
            t.setContent(obfuscateTicketContentPersonalData(t.getContent()));
            PrivTicketAbstractResponseItf tick = PrivTicketAbstractResponseItf.initFromTicket(t);
            response.add(tick);
        }
        return response;
    }


    /**
     * List the tickets called by support, allow access to all the tickets.
     * When closedAsWell is true, closed tickets are included.
     * This is just a summary list without messages and content.
     *
     * @param requester
     * @param closedAsWell
     * @param request
     * @return
     */
    public List<PrivTicketAbstractResponseItf> listSupportTickets(
            String requester,
            boolean closedAsWell,
            int pageSize,
            int pageNumber,
            String searchCriteria,
            HttpServletRequest request
    ) throws ITParseException, ITRightException {

        // Filter status
        ArrayList<String> status = new ArrayList<>();
        status.add(PrivTicketStatus.OPEN.name());
        status.add(PrivTicketStatus.RESP_PENDING.name());
        if ( closedAsWell ) {
            status.add(PrivTicketStatus.CLOSED.name());
            status.add(PrivTicketStatus.CLOSED_KB.name());
        }

        // analyze search criteria
        List<PrivTicket> tickets = null;
        int count = 0;
        if ( searchCriteria.isEmpty() ) {
            // get any tickets by id desc and per page
            // Validate pagination parameters
            if (pageNumber < 0 || pageSize <= 0) {
                throw new ITParseException("tickets-invalid-pagination-params");
            }

            // Create pageable with sorting by id descending
            Pageable pageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.DESC, "id"));
            Page<PrivTicket> resultPage = privTicketRepository.findByStatusIn(status, pageable);
            count = privTicketRepository.countByStatusIn(status);

            // Extract content from page
            tickets = resultPage.getContent();

        } else if ( searchCriteria.matches("^[0-9]+$") ) {
            // search by ticket id only
            long ticketId = Long.parseLong(searchCriteria);
            PrivTicket t;
            try {
                tickets = new ArrayList<>();
                t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));
                tickets.add(t);
                count=1;
            } catch (ITNotFoundException ignored) {
            }
        } else {
            // search by topic keywords
            tickets = privTicketRepository.findByTopicContainingIgnoreCaseAndStatusIn(searchCriteria,status);
            count = privTicketRepository.countByTopicContainingIgnoreCaseAndStatusIn(searchCriteria,status);
        }

        ArrayList<PrivTicketAbstractResponseItf> response = new ArrayList<>();
        for ( PrivTicket t : tickets ) {
            // Admin sees the personal data plain
            t.setTopic(this.decryptTicketContentPersonalData(t.getTopic()));
            t.setContent(this.decryptTicketContentPersonalData(t.getContent()));
            // Admin see the user email when accessible
            String owner = t.getUserLogin();
            if ( owner != null ) {
                if (owner.startsWith("email_")) {
                    // This is a public ticket
                    try {
                        owner = EncryptionHelper.decrypt(
                                owner.substring(6),
                                ticketsConfig.getTicketsAnonymousEncryptionIv(),
                                commonConfig.getEncryptionKey()
                        );
                        if ( owner == null ) owner = "anonymous";
                    } catch (Exception e) {
                        owner = "anonymous";
                        log.error("[tickets] Cannot decrypt anonymous ticket id {} - error during decryption", t.getId(), e);
                    }
                } else {
                    try {
                        User ow = userCommon.getUser(owner);
                        if (ow.isPersonalDataAccessible()) {
                            ow.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                            owner = ow.getEncEmail();
                            ow.cleanKeys();
                        }
                    } catch (ITNotFoundException ignored) {
                    }
                }
            } else owner = "unknown";
            PrivTicketAbstractResponseItf tick = PrivTicketAbstractResponseItf.initFromTicket(t, owner, true, count);
            response.add(tick);
        }
        return response;
    }

    // =====================================================================================================
    // Get count of assigned & pending tickets
    // =====================================================================================================

    /**
     * Count the pending and assigned tickets for the requester.
     * This is used to display a badge with the number of pending/assigned tickets in the support interface.
     *
     * @param requester
     * @param request
     * @return
     * @throws ITParseException
     * @throws ITRightException
     */
    public PrivTicketPendingResponseItf countPendingAndAssignedTickets(
            String requester,
            HttpServletRequest request
    ) throws ITRightException {

        PrivTicketPendingResponseItf ret = new PrivTicketPendingResponseItf();
        try {
            User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
            boolean isAdmin = u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER);

            if ( !isAdmin ) {
                ret.setAssigned(0);
                // User not having access to support just get 0
                if (!u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_USER)) {
                    ret.setPending(0);
                } else {
                    // For non admin, we count only the assigned tickets to the requester and pending tickets created by the requester
                    int pending = privTicketRepository.countByUserLoginAndStatusInAndUserPending(
                            requester,
                            List.of(PrivTicketStatus.OPEN.name(), PrivTicketStatus.RESP_PENDING.name()),
                            true
                    );
                    ret.setPending(pending);
                }
            } else {
                // For admin, we count all the pending tickets and all the assigned tickets to the requester
                int pending = privTicketRepository.countByStatusInAndAdminPending(
                        List.of(PrivTicketStatus.OPEN.name(), PrivTicketStatus.RESP_PENDING.name()),
                        true
                );
                int assigned = privTicketRepository.countByAssignedToAndStatusIn(
                        requester,
                        List.of(PrivTicketStatus.OPEN.name(), PrivTicketStatus.RESP_PENDING.name())
                );
                ret.setPending(pending);
                ret.setAssigned(assigned);
            }

        } catch (ITNotFoundException x) {
            throw new ITRightException("tickets-creation-user-not-found");
        }
        return ret;
    }


    // =====================================================================================================
    // Get one ticket with messages
    // =====================================================================================================

    public PrivTicketUserDetailResponseItf getOneUserTicket(
            String requester,
            long ticketId,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException {

        PrivTicket t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));

        // verify ticket belongs to requester or requester is support manager
        try {
            User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
            boolean isOwner = t.getUserLogin().equals(u.getLogin());
            boolean isAdmin = u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER);
            if ( isOwner || isAdmin  ) {
                // Get messages
                List<PrivTicketMessage> messages = privTicketMessageRepository.findByTicketIdOrderByCreationMsAsc(ticketId);
                // Change the pending flag for user, user get seen the ticket response
                if ( isOwner && t.isUserPending() ) {
                    t.setUserPending(false);
                    privTicketRepository.save(t);
                }
                // Build response
                if ( isAdmin ) {
                    // admin get plain text
                    t.setTopic(this.decryptTicketContentPersonalData(t.getTopic()));
                    t.setContent(this.decryptTicketContentPersonalData(t.getContent()));
                    for ( PrivTicketMessage m : messages ) {
                        m.setContent(this.decryptTicketContentPersonalData(m.getContent()));
                    }
                } else {
                    // user get obfuscated text
                    t.setTopic(obfuscateTicketContentPersonalData(t.getTopic()));
                    t.setContent(obfuscateTicketContentPersonalData(t.getContent()));
                    for ( PrivTicketMessage m : messages ) {
                        m.setContent(obfuscateTicketContentPersonalData(m.getContent()));
                    }
                }
                return PrivTicketUserDetailResponseItf.initFromTicketandMessages(t, messages);
            } else {
                throw new ITRightException("tickets-ticket-access-denied");
            }
        } catch (ITNotFoundException e) {
            throw new ITRightException("tickets-ticket-access-denied");
        }
    }

    /**
     * Get one ticket with all reply messages associated, for an anonymous user, the access key is required and
     * the personal data are obfuscated for the end user. The access key expires.
     *
     * Returns
     * ITOverQuotaException if the access key is valid but expired,
     * ITNotFoundException if the ticket does not exist
     * ITRightException if the access key is invalid
     */
    public PrivTicketUserDetailResponseItf getOneAnonymousTicket(
            String accessKey,
            long ticketId,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException, ITOverQuotaException {

        PrivTicket t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));

        // verify ticket accessKey and returns
        if ( t.getDirectAccessToken().equals(accessKey) ) {
          if ( t.getDirectAccessTokenExpiryMs() > Now.NowUtcMs() ) {

              List<PrivTicketMessage> messages = privTicketMessageRepository.findByTicketIdOrderByCreationMsAsc(ticketId);

              t.setTopic(obfuscateTicketContentPersonalData(t.getTopic()));
              t.setContent(obfuscateTicketContentPersonalData(t.getContent()));
              for ( PrivTicketMessage m : messages ) {
                  m.setContent(obfuscateTicketContentPersonalData(m.getContent()));
              }

              return PrivTicketUserDetailResponseItf.initFromTicketandMessages(t, messages);

          } else {
              throw new ITOverQuotaException("tickets-ticket-access-expired");
          }
        } else {
            throw new ITRightException("tickets-ticket-access-denied");
        }

    }


    /**
     * Get One ticket with all reply messages associated, for support manager with more details than user.
     * Assuming user is support manager, verified by API.
     *
     * @param requester
     * @param ticketId
     * @param request
     * @return
     * @throws ITParseException
     * @throws ITRightException
     * @throws ITNotFoundException
     */
    public PrivTicketSupportResponseItf getOneSupportTicket(
            String requester,
            long ticketId,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException {

        PrivTicket t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));

        try {
            // verify ticket belongs to requester or requester is support manager
            // For real, only support manager can access this API, just make it sure
            User u = userCommon.getUser(requester); // will throw ITNotFoundException if not valid
            boolean isOwner = t.getUserLogin().equals(u.getLogin());
            boolean isAdmin = u.isInRole(UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER);
            if ( !isOwner && !isAdmin  ) throw new ITRightException("tickets-ticket-access-denied");

            // Get the ticket owner name (when the ticket has been created by public form, it starts with email_
            String fullName = "John Doe";
            if ( t.getUserLogin().startsWith("email_") ) {
                try {
                    fullName = EncryptionHelper.decrypt(
                            t.getUserLogin().substring(6),
                            ticketsConfig.getTicketsAnonymousEncryptionIv(),
                            commonConfig.getEncryptionKey()
                    );
                    if ( fullName == null ) fullName = "anonymous";
                } catch (Exception e) {
                    fullName = "anonymous";
                    log.error("[tickets] Cannot decrypt anonymous ticket id {} - error during decryption", t.getId(), e);
                }
            } else {
                User o = userCommon.getUser(t.getUserLogin()); // will throw ITNotFoundException if not valid
                // get Full name
                if (o.isPersonalDataAccessible()) {
                    o.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                    String firstName = o.getEncProfileFirstName();
                    String lastName = o.getEncProfileLastName();
                    if (firstName != null && !firstName.isEmpty()) {
                        fullName = firstName + " ";
                    }
                    if (lastName != null && !lastName.isEmpty()) {
                        fullName += lastName;
                    }
                    fullName = fullName.trim();
                    o.cleanKeys();
                }
            }
            String assignedToFN = "Unassigned";
            try {
                if ( t.getAssignedTo() != null && !t.getAssignedTo().isEmpty()) {
                    User assignedTo = userCommon.getUser(t.getAssignedTo());
                    if (assignedTo.isPersonalDataAccessible()) {
                        assignedTo.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                        String firstName = assignedTo.getEncProfileFirstName();
                        String lastName = assignedTo.getEncProfileLastName();
                        if (firstName != null && !firstName.isEmpty()) {
                            assignedToFN = firstName + " ";
                        }
                        if (lastName != null && !lastName.isEmpty()) {
                            assignedToFN += lastName;
                        }
                        assignedToFN = assignedToFN.trim();
                    }
                }
            } catch (ITNotFoundException ignored) {}

            // decrypt content for support manager
            t.setTopic(this.decryptTicketContentPersonalData(t.getTopic()));
            t.setContent(this.decryptTicketContentPersonalData(t.getContent()));
            t.setTechContext(this.decryptTicketContentPersonalData(t.getTechContext()));

            PrivTicketSupportResponseItf ret = PrivTicketSupportResponseItf.initFromTicket(t, fullName, assignedToFN);

            // Get messages
            List<PrivTicketMessage> messages = privTicketMessageRepository.findByTicketIdOrderByCreationMsAsc(ticketId);
            if (messages != null) {
                for (PrivTicketMessage m : messages) {
                    String responderName = "John Doe";
                    if ( m.getResponderLogin().startsWith("email_") ) {
                        // publicly created tickets responded by owner
                        responderName = fullName;
                    } else {
                        try {
                            User responder = userCommon.getUser(m.getResponderLogin());
                            if (responder.isPersonalDataAccessible()) {
                                responder.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                                String firstName = responder.getEncProfileFirstName();
                                String lastName = responder.getEncProfileLastName();
                                if (firstName != null && !firstName.isEmpty()) {
                                    responderName = firstName + " ";
                                }
                                if (lastName != null && !lastName.isEmpty()) {
                                    responderName += lastName;
                                }
                                responderName = responderName.trim();
                            }
                        } catch (ITParseException ignored) {
                        }
                    }

                    m.setContent(this.decryptTicketContentPersonalData(m.getContent()));
                    PrivSupportMessageContent resp = PrivSupportMessageContent.initFromMessage(responderName, m);
                    ret.getResponses().add(resp);
                }
            }
            return ret;
        } catch (ITNotFoundException e) {
            log.warn("[tickets] Missing information to access ticket {}",e.getMessage());
            throw new ITRightException("tickets-ticket-access-denied");
        }
    }

    // =====================================================================================================
    // Get the list of Ticket Managers
    // =====================================================================================================

    /**
     * Get the list of support managers with their id, login and full name. This is used to display the list of
     * support managers in the ticket assignment dropdown in the support interface.
     */
    public List<PrivTicketSupportManagersResponseItf> getSupportManagers(
            String requester,
            HttpServletRequest request
    ) throws ITParseException {

        List<PrivTicketSupportManagersResponseItf> ret = new ArrayList<>();
        List<User> managers = userCommon.getUsersByRole(new ArrayList<>(List.of(new UsersRolesCache.StandardRoles[]{UsersRolesCache.StandardRoles.ROLE_SUPPORT_MANAGER})));
        for ( User m : managers ) {
            String fullName = m.getLogin();
            if ( m.isPersonalDataAccessible() ) {
                m.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                String firstName = m.getEncProfileFirstName();
                String lastName = m.getEncProfileLastName();
                if ( firstName != null && !firstName.isEmpty()) {
                    fullName = firstName + " ";
                }
                if ( lastName != null && !lastName.isEmpty()) {
                    fullName += lastName;
                }
                fullName = fullName.trim();
                m.cleanKeys();
            }
            PrivTicketSupportManagersResponseItf manager = new PrivTicketSupportManagersResponseItf();
            manager.setSupportManagerLogin(m.getLogin());
            manager.setSupportManagerFullName(fullName);
            ret.add(manager);
        }
        return ret;
    }

    // =====================================================================================================
    // Ai response API
    // =====================================================================================================

    /**
     * Generate a response from AI and knowledge base for a given ticket. This is used to provide a proposed
     * response to the support manager when he is answering a ticket.
     * Only Support manager can call this API, verified upstream.
     */
    public PrivTicketAiResponseResponseItf getAiResponse(
            String requester,
            long ticketId,
            HttpServletRequest request
    ) throws ITParseException, ITNotFoundException {
        PrivTicket t = privTicketRepository.findById(ticketId).orElseThrow(()->new ITNotFoundException("tickets-ticket-not-found"));
        return PrivTicketAiResponseResponseItf.initFromLlmQueryResponseItf(privTicketsKBService.proposePrivateResponseWithAI(t));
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


    // =====================================================================================================
    // Get The FAQ Tickets, public and private
    // =====================================================================================================

    protected List<PrivTicket> _publicFaqCache = null;
    protected long _publicFaqCacheLastUpdateMs = 0;

    public List<PrivTicketFaqResponseItf> listFaqTickets(
            String requester,
            HttpServletRequest request,
            int pageSize,
            int pageNumber
    ) throws ITParseException {

        List<PrivTicket> tickets;
        if (requester == null) {
            // Public faq only
            if ( _publicFaqCacheLastUpdateMs == 0 || (Now.NowUtcMs() - _publicFaqCacheLastUpdateMs) > 2*Now.ONE_MINUTE || _publicFaqCache == null || _publicFaqCache.isEmpty() ) {
                _publicFaqCache = privTicketRepository.findByFaqPublicTrueAndStatusInOrderByIdDesc(List.of(PrivTicketStatus.CLOSED_KB.name(), PrivTicketStatus.CLOSED.name()));
                _publicFaqCacheLastUpdateMs = Now.NowUtcMs();
            }
            tickets = _publicFaqCache;
        } else {
            // Private faq
            tickets = privTicketRepository.findByFaqEligibleTrueAndStatusInOrderByIdDesc(List.of(PrivTicketStatus.CLOSED_KB.name(), PrivTicketStatus.CLOSED.name()));
        }

        ArrayList<PrivTicketFaqResponseItf> response = new ArrayList<>();
        int skip = pageNumber * pageSize;
        int count = pageSize;
        for (PrivTicket t : tickets) {
            if (skip == 0) {
                if (count > 0) {
                    // Admin sees the personal data plain
                    t.setTopic(obfuscateTicketContentPersonalData(t.getTopic()));
                    t.setContent(obfuscateTicketContentPersonalData(t.getContent()));
                    PrivTicketFaqResponseItf tick = PrivTicketFaqResponseItf.initFromTicket(t, tickets.size());
                    response.add(tick);
                    count--;
                } else break;
            } else skip--;
        }
        return response;
    }


}
