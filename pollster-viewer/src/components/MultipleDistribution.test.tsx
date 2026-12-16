import { render, screen, within } from '@testing-library/react';
import { MultipleDistribution } from './MultipleDistribution';

describe('MultipleDistribution', () => {
  it('says "1 respondent" in the singular', () => {
    render(<MultipleDistribution selections={{ '2': 1, '3': 4 }} />);
    expect(screen.getByText('1 respondent')).toBeInTheDocument();
    expect(screen.getByText('4 respondents')).toBeInTheDocument();
  });
});

describe('MultipleDistribution order', () => {
  it('sorts rows by selection count numerically', () => {
    render(<MultipleDistribution selections={{ '10': 1, '2': 3, '1': 2 }} />);
    const labels = screen
      .getAllByRole('listitem')
      .map((li) => within(li).getByText(/selection/).textContent);
    expect(labels).toEqual(['1 selection', '2 selections', '10 selections']);
  });

  it('renders nothing for an empty distribution', () => {
    const { container } = render(<MultipleDistribution selections={{}} />);
    expect(container).toBeEmptyDOMElement();
  });
});
