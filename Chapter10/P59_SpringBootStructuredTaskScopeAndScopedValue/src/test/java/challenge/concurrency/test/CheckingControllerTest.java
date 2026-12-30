package challenge.concurrency.test;

import challenge.concurrency.controller.CheckingController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import challenge.concurrency.exception.GlobalExceptionHandler;
import challenge.concurrency.filter.TicketFilter;
import challenge.concurrency.service.CheckingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(CheckingController.class)
@Import({TicketFilter.class, GlobalExceptionHandler.class})
class CheckingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CheckingService checkingService;

    @Test
    void shouldAcceptRequestAndPropagateTicketId() throws Exception {
        MvcResult result = mockMvc.perform(get("/healthcheck/Mark"))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Ticket-id"))
                .andReturn();

        String ticketId = result.getResponse().getHeader("Ticket-id");
        String body = result.getResponse().getContentAsString();

        assertThat(ticketId).isNotBlank();
        assertThat(body).contains("Dear Mark")
                .contains("ticket #" + ticketId);

        verify(checkingService).checkUserServicesAsync("Mark");
    }

    @Test
    void shouldReturnProblemDetailWithTicketIdWhenNameIsBlank() throws Exception {
        
        MvcResult result = mockMvc.perform(get("/healthcheck/{name}", " "))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("Ticket-id"))
                .andExpect(jsonPath("$.title").value("Invalid Request"))
                .andExpect(jsonPath("$.detail").value("Name must not be blank"))
                .andReturn();

        String ticketId = result.getResponse().getHeader("Ticket-id");
        assertThat(result.getResponse().getContentAsString()).contains(ticketId);

        verifyNoInteractions(checkingService);
    }

}
