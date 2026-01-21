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
     * Create a new ticket and the initial message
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
