package com.disk91;

import com.disk91.capture.tests.CaptureTestsService;
import com.disk91.data.tests.DataTestsService;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tests.LLMTestsService;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.devices.tests.DevicesTestsService;
import com.disk91.integration.tests.IntegrationTestsService;
import com.disk91.tickets.tests.TicketsTestsService;
import com.disk91.users.tests.UsersTestsService;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

@EnableScheduling
@EnableWebMvc
@Configuration
@EnableAsync
@SpringBootApplication
public class ItcApplication implements CommandLineRunner, ExitCodeGenerator {

    public static boolean requestingExitForStartupFailure = false;

    // Set by the tests execution when the application must stop once the tests are done
    public static volatile boolean requestingExitAfterTests = false;
    public static volatile int testsExitCode = 0;

    public static ApplicationContext context;

    public static void main(String[] args) {
        context = SpringApplication.run(ItcApplication.class, args);
        if (ItcApplication.requestingExitForStartupFailure) {
            exit();
        }
        if (ItcApplication.requestingExitAfterTests) {
            // The tests are executed in run(), called by SpringApplication.run: the context can be closed safely here
            final int code = testsExitCode;
            SpringApplication.exit(context, () -> code);
            System.out.println("------------- TESTS DONE, EXIT CODE " + code + " --------------");
            System.exit(code);
        }
    }


    @Override
    public void run(String... args) throws Exception {
        long pid = ProcessHandle.current().pid();
        System.out.println("-------------- GO ("+pid+")--------------");
        testsExecution();
    }

    public static void exit() {

        int exitCode = SpringApplication.exit(context, new ExitCodeGenerator() {
            @Override
            public int getExitCode() {
                return 0;
            }
        });
        // Bug in springboot, calling exit is create a deadlock
        //System.exit(exitCode);
        System.out.println("------------- GONE --------------");
    }

    public int getExitCode() {
        return 0;
    }

    @Autowired
    protected CommonConfig commonConfig;

    public static final String ANSI_RESET = "\u001B[0m";
    public static final String ANSI_GREEN = "\u001B[32m";
    public static final String ANSI_RED = "\u001B[31m";
    public static final String ANSI_BLUE = "\u001B[34m";

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected UsersTestsService usersTestsService;

    @Autowired
    protected CaptureTestsService captureTestsService;

    @Autowired
    protected IntegrationTestsService integrationTestsService;

    @Autowired
    protected TicketsTestsService ticketsTestsService;

    @Autowired
    protected LLMTestsService llmTestsService;

    @Autowired
    protected DevicesTestsService devicesTestsService;

    @Autowired
    protected DataTestsService dataTestsService;

    protected void testsExecution() {
        if ( commonConfig.isCommonTestEnabled() ) {
            System.out.println(ANSI_BLUE+"================ Running Tests ========================"+ANSI_RESET);
            // Background tasks check this flag to not interfere with the tests
            commonTestsService.setFunctionalTestsRunning(true);
            try {
                usersTestsService.runTests();
                try {
                    devicesTestsService.runTests();
                } finally {
                    devicesTestsService.cleanTests();
                }
                try {
                    dataTestsService.runTests();
                } finally {
                    dataTestsService.cleanTests();
                }
                captureTestsService.runTests();
                integrationTestsService.runTests();
                ticketsTestsService.runTests();
                if ( !commonConfig.getLlmProvider().isEmpty() ) {
                    llmTestsService.runTests();
                    llmTestsService.cleanTests();
                }


                captureTestsService.cleanTests();
                ticketsTestsService.cleanTests();
                System.out.println(ANSI_GREEN+"================ TESTS SUCCESS ========================"+ANSI_RESET);
                testsExitCode = 0;
            } catch (ITParseException e) {
                System.out.println(ANSI_RED+"[ERROR] "+e.getMessage()+ANSI_RESET);
                System.out.println(ANSI_RED+"================ TESTS FAILED ========================"+ANSI_RESET);
                testsExitCode = 1;
                // With the exit option, main() closes the context and stops with the exit code
                if ( !commonConfig.isCommonTestExitAfter() ) exit();
            } catch (RuntimeException e) {
                System.out.println(ANSI_RED+"[ERROR] Unexpected "+e+ANSI_RESET);
                System.out.println(ANSI_RED+"================ TESTS FAILED ========================"+ANSI_RESET);
                testsExitCode = 1;
                if ( !commonConfig.isCommonTestExitAfter() ) throw e;
            } finally {
                commonTestsService.setFunctionalTestsRunning(false);
                requestingExitAfterTests = commonConfig.isCommonTestExitAfter();
            }
        }
    }

}
